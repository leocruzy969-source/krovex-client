# Deck toolkit (`com.krovex.launcher.ui.deck`)

Swing parts for the launcher's deck look (design/launcher-deck: `gen-mockups.py` tokens, `shots/*.png`).
Every colour goes through `Glass.c(argb)`, so Krovex Green and Black recolour it; state colours (live / warn /
danger) stay. Expensive faces are cached per size through `Glass.piece(...)`. Animations use `FrameTimer`.

## Tokens, fonts, painters: `Deck`
- Sizes: `PAD` 26 (side padding inside the panel), `ASIDE` 272, `GAP` 16, `CARD_R` 16.
- Colours (purple design values, call `Deck.c(...)`): `TEXT TEXT2 MUTED LINE LINE2 CHIP INPUT ACTIVE HL L1 L2 ACC ACC3 BG`;
  shortcuts `text() text2() muted() line() line2()`; state `live() warn() danger()` (not tinted).
- Fonts (loaded once from `/assets/fonts/deck-*.ttf`): `sans(weight, size[, tracking])` (Inter 400/500/600 when the
  launcher font is Inter, otherwise the font picked in Settings), `mono(weight, size, tracking)` (JetBrains Mono),
  `serif(size)` (Instrument Serif Italic), `eyebrow()` (mono 11, .20em: draw text in upper case).
  The deck cuts are Latin only (no star glyph etc.): draw symbols with `DeckIcons`.
- Painters: `backdrop(g,w,h)`, `panel(g,x,y,w,h,r)`, `card(g,x,y,w,h,r,ring)`, `well(g,...)` (flat strip / nav column),
  `tile(g,x,y,size,r,topArgb,bottomArgb)` (0,0 = theme gradient), `pill(g,x,y,w,h,r,Look,hover,enabled)` (r -1 = round),
  `ink(Look)` (text colour for a pill look), `dot(g,cx,cy,size,colour)`, `divider(g,x,y,w)`, `round(...)`, `centredText(...)`.
- `Deck.Look`: `NORMAL` (dark pill + hairline), `ACTIVE` (lit tab), `PRIMARY` (lavender gradient + glow), `WHITE` (hero
  button), `GHOST` (see-through on colour), `DANGER` (red gradient), `PLAIN` (nothing but hover; items in a group).

## Components
| Class | Use |
|---|---|
| `DeckButton(text, Look, Runnable)` | Pill button. `.icon(name) .height(h) .fontSize(px) .weight(w) .padX(px) .count("4") .stretch() .minWidth(w) .look(Look)`. `DeckButton.iconButton(icon, tooltip, action)` = round 32 px `.icob` (`.height(30)` for 30). Icon colour follows `setForeground`. |
| `PillGroup(height, key -> ...)` | Tab bar / filter group / view toggle. `.add(key, label, icon, count)` returns the item button, `.select(key)`, `.selected()`, `.setCount(key, n)`, `.setCompact(true)` hides icons. Height 42 = header tabs, 40 = page groups. |
| `PageHead(eyebrow, title, accent)` | Mono eyebrow + Inter 30 title + serif italic accent + full-width divider. `HEIGHT` 91. `.right()` = FlowLayout slot on the right (Back pill, sub tabs). `.setTexts(...)`. Put it NORTH of a deck page; body starts 18 px below. |
| `DeckCard(layout)` | Card panel. `.pad(...)`, `.ring(true)` (selected / primary), `.hoverable()` (hover fade and click squeeze), `.well()` (flat), `.radius(r)`. Needs a few px of room around it for the shadow. Every card tilts toward the mouse with a light patch, together with everything on it as ONE sheet, see `Tilt` (`.noTilt()` keeps it flat; very big cards only get the light). A card on a card that turns is a part of that sheet; rows inside a card use `TiltPanel.steady()`. Nothing special is needed for parts that animate: their `repaint()` redraws the turned card. `paintOver(g)` = words or lines a card draws itself, over its face and under its children. |
| `DeckTile(size, radius, icon)` | Gradient icon tile with a white line icon. `DeckTile.logo(size, r)` = K tile; `.instanceColour(logoId)` / `.colours(top, bottom)`; static `paint(g, x, y, size, r, logoId)` for renderers. |
| `DeckChip(text)` | Mono chip, 20 high. `.caps() .live() / .live(bool) .accent() .onColour() .icon(name) .height(18)`; `setText("")` hides it. |
| `DeckField(placeholder, searchIcon)` | Pill text field. `.height(h) .width(w) .onChange(Runnable)`. |
| `DeckSwitch(on, value -> ...)` | 44 x 24 switch (a JToggleButton, keyboard works). |
| `DeckText(text, font, colour)` | Painted one-line text (cut with "..."). `DeckText.wrap(text, font, colour, maxLines)` = paragraph whose height follows its width; `.bullet()` (lavender dot, list items), `.lineGap(f)`. |
| `DeckFooter(version)` | Footer line (hint left, version right). MainWindow owns it; pages give the hint through `DeckPage`. |
| `DeckTable.style(JTable)` / `DeckTable.header(align)` | Table look: 46 px rows, no grid, mono caps header band. Put the table in a `DeckCard`. |
| `DeckScroll.of(view)` / `DeckScroll.Body(layout)` | See-through scroll pane (22 px wheel step) / a Scrollable panel that tracks the viewport width. |
| `DeckIcons` | `icon(name, size[, colour[, stroke]])` (Icon; no colour = the component's foreground), `paint(g, name, x, y, size, colour, stroke)`, `logo(size, brand)` / `logo(g, x, y, size, brand)` (the K). Names: home grid list compass gear search play plus dots trash refresh down up undo friends spark palette type link user lock cpu window hook globe wand sliders box check folder star starFilled warn close min max chevron arrowRight arrowLeft back download. |
| `DeckComponent` | Base for painted parts (gives a plain JComponent an accessible context). |
| `DeckPage` | Marker for pages made for the panel: `MainWindow.setCenter` shows them edge to edge (pad yourself with `Deck.PAD`) and puts `footerHint()` in the footer. Other pages get side margins. |

## A page, in short
```java
final class MyPage extends JPanel implements DeckPage {
    MyPage() {
        super(new BorderLayout());
        setOpaque(false);
        PageHead head = new PageHead("Settings", "Appearance", "make it yours.");
        head.right().add(new DeckButton("Back", Deck.Look.NORMAL, back).icon("arrowLeft"));
        add(head, BorderLayout.NORTH);
        DeckScroll.Body body = new DeckScroll.Body(new BorderLayout());
        body.setBorder(BorderFactory.createEmptyBorder(18, Deck.PAD, 18, Deck.PAD));
        add(DeckScroll.of(body), BorderLayout.CENTER);
    }
    @Override public String footerHint() { return "Changes save at once."; }
}
```

## Shell hooks other pages rely on (outside this folder)
- `ui/DeckShell` = the panel (header with tabs Home / Instances / Explore / Settings, search, New instance; page area; footer).
- `MainWindow`: private `setCenter(JComponent)` and `openInstance(Installation)` keep their signatures (ExportInstanceDialog
  calls them by reflection). Tabs: `showLibrary()` (Home), `showInstances(query)`, `showExplore()`, `showAppearance()`.
- `InstancePage.runAction("explore" | "settings" | "export" | "delete" | "link")`: used by the Explore tab and the
  Instances card menu. Keep it when restyling InstancePage.
- `CreateInstanceDialog.openImport()`: opens the dialog on its Import modpack step (call before `setVisible`).
- `AccountSidebarPanel.loadHead(account, image -> ...)`: 8x8 skin face + hat, loaded off the event thread.
- `Glass.piece(g, key, x, y, w, h, pad, painter)` / `Glass.opaquePiece(...)`: public door to the picture cache.
