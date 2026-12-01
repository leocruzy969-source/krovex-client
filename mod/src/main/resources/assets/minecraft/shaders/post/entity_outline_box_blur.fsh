#version 330

// Krovex override of vanilla's entity-outline blur (the last two passes of the Glowing outline).
// With Radius == 2.0 exactly (Player Outline off) this is vanilla's shader, unchanged.
// Otherwise (Player Outline on) it draws a thin crisp line on the silhouette plus a soft glow that fades outward:
//  - Radius is the reach of the glow (set by the Thickness slider through OutlineThickness.java)
//  - the colour is kept as one flat hue (rgb / max channel); only the opacity changes, so the line and glow are one colour

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(std140) uniform BlurConfig {
    vec2 BlurDir;
    float Radius;
};

uniform sampler2D InSampler;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec2 oneTexel = 1.0 / InSize;
    vec2 sampleStep = oneTexel * BlurDir;

    vec4 blurred = vec4(0.0);
    float radius = max(abs(Radius), 1.0);       // a negative Radius = the crisp look, positive = the soft glow look
    for (float a = -radius + 0.5; a <= radius; a += 2.0) {
        blurred += texture(InSampler, texCoord + sampleStep * a);
    }
    blurred += texture(InSampler, texCoord + sampleStep * radius) / 2.0;

    if (abs(Radius - 2.0) < 0.005) {
        fragColor = vec4((blurred / (radius + 0.5)).rgb, blurred.a);      // vanilla
        return;
    }

    float m = max(max(blurred.r, blurred.g), blurred.b);
    vec3 hue = m > 0.0001 ? blurred.rgb / m : vec3(0.0);
    // average (not sum) the coverage, so it falls off smoothly with distance instead of saturating into a band
    float coverage = blurred.a / (radius + 0.5);

    if (BlurDir.y > 0.5) {
        // last blur pass: shape the profile. A straight edge peaks at about 2 / (radius + 0.5) here, so normalise to ~1 on the line.
        float n = clamp(coverage * (radius + 0.5) * 0.5, 0.0, 1.0);
        if (Radius < 0.0) {
            // crisp: a sharp, fully opaque thin outline hugging the silhouette with only a faint halo
            float line = smoothstep(0.40, 0.50, n);
            float halo = pow(n, 2.2) * 0.22;
            fragColor = vec4(hue, clamp(max(line, halo), 0.0, 1.0));
        } else {
            float line = smoothstep(0.62, 0.88, n);                // thin and crisp, right on the silhouette
            float glow = pow(n, 1.6) * 0.8;                        // soft halo fading outward
            fragColor = vec4(hue, clamp(max(line, glow), 0.0, 1.0));
        }
    } else {
        fragColor = vec4(hue, coverage);
    }
}