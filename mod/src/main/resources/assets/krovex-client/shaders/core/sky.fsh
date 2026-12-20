#version 330

// Krovex sky layers: vanilla position_color with dithering. Half a step of noise is added before the 8-bit colour buffer
// rounds, so dark gradients and soft glows show no bands. For faint layers the noise is scaled up by 1 / alpha, so what
// reaches the buffer after blending is still about half a step. ModelOffset (unused by the vertex shader) carries a
// per-layer offset so stacked layers do not add the same noise to a pixel.
// (no apostrophes anywhere: the VulkanMod shader converter cannot parse them)

#moj_import <minecraft:dynamictransforms.glsl>

in vec4 vertexColor;

out vec4 fragColor;

void main() {
    vec4 color = vertexColor;
    if (color.a == 0.0) {
        discard;
    }
    color *= ColorModulator;
    vec2 p = gl_FragCoord.xy + ModelOffset.xy;
    float noise = fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
    color.rgb += (noise - 0.5) / (255.0 * max(color.a, 0.0625));
    fragColor = color;
}
