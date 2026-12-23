#version 330

// Falling logos and pictures. texCoord.x above 1.5 = the edge of a card, which has no picture.
// The tint goes up to twice the colour, so a card can flash in the light while it turns.

uniform sampler2D PictureSampler;

in vec2 texCoord;
in vec4 tint;

out vec4 fragColor;

void main() {
    vec4 c = texture(PictureSampler, clamp(texCoord, vec2(0.0), vec2(1.0)));
    if (texCoord.x > 1.5) c = vec4(1.0);
    float a = c.a * tint.a;
    if (a < 0.003) discard;
    fragColor = vec4(min(c.rgb * tint.rgb * 2.0, vec3(1.0)), a);
}
