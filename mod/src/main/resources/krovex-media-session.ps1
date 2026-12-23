# Krovex Client: reads the now-playing state of a music app from the Windows media session (the same source as
# the volume flyout), so no sign-in is needed. Prints one line per second:
#   none
#   <playing 0/1> TAB <position ms> TAB <duration ms, 0 = unknown> TAB <cover token> TAB <app id> TAB <artist> TAB <title>
# -App says which app: a pattern for its app id, or * for the session Windows calls the current one (see MusicApp.java).
# The cover token changes whenever a new cover image was written to -CoverPath (64x64 PNG).
# Optional argument: toggle | next | previous | "seek <ms>"  -> sends that command to the app once and exits.
# While running, a line on stdin (play / pause / toggle / next / previous / seek) is sent to the app too, and "app <pattern>"
# changes the app, so the game never has to start a second PowerShell (each new one can flash a console window for a moment).
param([string]$Command = '', [string]$CoverPath = '', [string]$App = 'spotify')
$ErrorActionPreference = 'SilentlyContinue'
[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false)
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
function Await($operation, $resultType) {
    $task = $asTask.MakeGenericMethod($resultType).Invoke($null, @($operation))
    [void]$task.Wait(5000)
    $task.Result
}
[void][Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime]
[void][Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties, Windows.Media.Control, ContentType = WindowsRuntime]
$manager = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
if ($null -eq $manager) { [Console]::Out.WriteLine('none'); exit 1 }

# The session of the chosen app; with several (two browsers) the one that plays, then the one Windows shows
function Find-Session {
    $now = $manager.GetCurrentSession()
    if ($script:App -eq '*') { return $now }
    $found = @($manager.GetSessions() | Where-Object { $_.SourceAppUserModelId -match $script:App })
    foreach ($session in $found) { if ($session.GetPlaybackInfo().PlaybackStatus -eq 'Playing') { return $session } }
    if ($null -ne $now -and $now.SourceAppUserModelId -match $script:App) { return $now }
    if ($found.Count -gt 0) { return $found[0] }
    return $null
}

function Send-Command($name) {
    $session = Find-Session
    if ($null -eq $session) { return }
    switch ($name) {
        'play'     { [void](Await ($session.TryPlayAsync()) ([bool])) }
        'pause'    { [void](Await ($session.TryPauseAsync()) ([bool])) }
        'toggle'   { [void](Await ($session.TryTogglePlayPauseAsync()) ([bool])) }
        'next'     { [void](Await ($session.TrySkipNextAsync()) ([bool])) }
        'previous' { [void](Await ($session.TrySkipPreviousAsync()) ([bool])) }
        default {
            # "seek <ms>": jump to that point of the song (TimeSpan ticks = ms * 10000)
            if ($name -match '^seek (\d+)$') { [void](Await ($session.TryChangePlaybackPositionAsync([int64]$Matches[1] * 10000)) ([bool])) }
        }
    }
}

if ($Command -ne '') {
    Send-Command $Command
    exit 0
}

# Writes the song's cover to $path; returns its new token, '' without a cover, or the old token when the picture is the same
function Save-Cover($props, $path) {
    try {
        if ($null -eq $props.Thumbnail -or $path -eq '') { return '' }
        [void][Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType = WindowsRuntime]
        $ras = Await ($props.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
        if ($null -eq $ras) { return '' }
        $asStream = [System.IO.WindowsRuntimeStreamExtensions].GetMethod('AsStreamForRead', [Type[]]@([Windows.Storage.Streams.IInputStream]))
        $stream = $asStream.Invoke($null, @($ras))
        $ms = New-Object System.IO.MemoryStream
        $stream.CopyTo($ms)
        $hash = [Convert]::ToBase64String([System.Security.Cryptography.SHA1]::Create().ComputeHash($ms.ToArray()))
        if ($hash -eq $script:coverHash -and $script:coverToken -ne '') { $ms.Dispose(); return $script:coverToken }
        $ms.Position = 0
        Add-Type -AssemblyName System.Drawing
        $img = [System.Drawing.Image]::FromStream($ms)
        $bmp = New-Object System.Drawing.Bitmap 64, 64
        $g = [System.Drawing.Graphics]::FromImage($bmp)
        $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
        # a wide picture (a video's still) fills the square, its middle showing
        $side = [Math]::Min($img.Width, $img.Height)
        $from = New-Object System.Drawing.Rectangle ([int](($img.Width - $side) / 2)), ([int](($img.Height - $side) / 2)), $side, $side
        $g.DrawImage($img, (New-Object System.Drawing.Rectangle 0, 0, 64, 64), $from, [System.Drawing.GraphicsUnit]::Pixel)
        $g.Dispose()
        $tmp = $path + '.tmp'
        $bmp.Save($tmp, [System.Drawing.Imaging.ImageFormat]::Png)
        $img.Dispose(); $bmp.Dispose(); $ms.Dispose()
        Move-Item -LiteralPath $tmp -Destination $path -Force
        $script:coverHash = $hash
        return [string][DateTime]::UtcNow.Ticks
    } catch { return '' }
}
$lastKey = ''
$coverToken = ''
$coverHash = ''
$coverLooks = 0

$stdin = New-Object System.IO.StreamReader([Console]::OpenStandardInput())
$pending = $stdin.ReadLineAsync()

while ($true) {
    $line = 'none'
    $session = Find-Session
    if ($null -ne $session) {
        $props = Await ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
        $info = $session.GetPlaybackInfo()
        $timeline = $session.GetTimelineProperties()
        if ($null -ne $props -and -not [string]::IsNullOrEmpty($props.Title)) {
            $playing = [int]($info.PlaybackStatus -eq 'Playing')
            # apps that do not tell where the song is leave the timeline at zero: length 0, position 0
            $duration = $timeline.EndTime.TotalMilliseconds - $timeline.StartTime.TotalMilliseconds
            $position = 0
            if ($duration -gt 0) {
                $position = $timeline.Position.TotalMilliseconds - $timeline.StartTime.TotalMilliseconds
                $rate = if ($null -eq $info.PlaybackRate -or $info.PlaybackRate -le 0) { 1 } else { $info.PlaybackRate }
                if ($playing -eq 1) { $position += ([DateTimeOffset]::UtcNow - $timeline.LastUpdatedTime).TotalMilliseconds * $rate }
                $position = [Math]::Max(0, [Math]::Min($position, $duration))
            }
            $source = $session.SourceAppUserModelId
            $key = $source + '|' + $props.Artist + '|' + $props.Title
            # browsers hand in the new cover a moment after the new title: look again a few times
            if ($key -ne $lastKey) { $lastKey = $key; $coverLooks = 5 }
            if ($coverLooks -gt 0) { $coverLooks--; $coverToken = Save-Cover $props $CoverPath }
            $line = ('{0}' + [char]9 + '{1}' + [char]9 + '{2}' + [char]9 + '{3}' + [char]9 + '{4}' + [char]9 + '{5}' + [char]9 + '{6}') -f $playing, [int64]$position, [int64]$duration, $coverToken, $source, ($props.Artist -replace '\s', ' '), ($props.Title -replace '\s', ' ')
        }
    }
    [Console]::Out.WriteLine($line)
    [Console]::Out.Flush()
    # wait ~0.9 s, answering commands from the game as they arrive (async read: never blocks the loop)
    for ($i = 0; $i -lt 9; $i++) {
        if ($pending.IsCompleted) {
            if ($pending.IsFaulted -or $null -eq $pending.Result) { exit 0 }   # the game closed our stdin: stop
            $said = $pending.Result.Trim()
            if ($said.StartsWith('app ')) { $App = $said.Substring(4); $lastKey = '' } else { Send-Command $said }
            $pending = $stdin.ReadLineAsync()
            break
        }
        Start-Sleep -Milliseconds 100
    }
}
