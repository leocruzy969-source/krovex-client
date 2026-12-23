#version 330

// Blocks and people of the Lobby: the picture of the block x three layers of baked light (sky, sun, fire; stored as square
// roots), haze, a soft shoulder for bright spots. The alpha that is written is not see-through-ness but how blurry this
// point is (0.5 = sharp, more = behind the focus, less = in front), for the blur passes that follow.
// lamp = how bright the fire is that this glowing surface belongs to (1 = as baked, 0 = switched off).
// Extra.x = 1 while drawing the mirror picture for the water: only what is above the water level (Water.x) then.

layout(std140) uniform KrovexLobby {
    mat4 ViewProj;
    vec4 Eye;
    vec4 SkyLight;
    vec4 SunLight;
    vec4 FireLight;
    vec4 Haze;
    vec4 Lens;
    vec4 Water;
    vec4 Extra;
};

uniform sampler2D BlockSampler;

in vec2 texCoord;
in vec4 light;
in vec3 place;
in vec4 clip;
in float lamp;

out vec4 fragColor;

void main() {
    vec4 tex = texture(BlockSampler, texCoord);
    if (tex.a < 0.5) discard;
    if (Extra.x > 0.5 && place.y < Water.x + 0.01) discard;
    float grain = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    if (light.a > 0.5 && light.a < 0.999 && grain >= light.a * 2.0 - 1.0) discard;
    bool flame = light.a > 126.5 / 255.0 && light.a < 0.5;
    if (flame && lamp < 0.6 && grain >= lamp * 1.7 - 0.02) discard;
    vec3 base = pow(tex.rgb, vec3(2.2));
    vec3 amount = light.rgb * light.rgb;
    vec3 col = base * (SkyLight.rgb * amount.x + SunLight.rgb * amount.y + FireLight.rgb * amount.z * 2.0 + SkyLight.w);
    if (flame || light.a < 0.5 / 255.0) {
        vec3 cold = mix(vec3(dot(col, vec3(0.3, 0.6, 0.1))), col, 0.55) * 0.42;
        col = mix(cold, base * (0.9 + 0.8 * base) * FireLight.w * max(sqrt(lamp), 1.0), clamp(lamp, 0.0, 1.0));
    }
    float away = clip.w;
    float haze = 1.0 - exp(-Haze.w * away);
    col = mix(col, Haze.rgb, haze);
    vec3 soft = 0.4 + 0.6 * (1.0 - exp(-(max(col, 0.4) - 0.4) / 0.6));
    col = pow(clamp(mix(col, soft, step(0.4, col)), 0.0, 1.0), vec3(1.0 / 2.2));
    float off = (away - Lens.x) / max(away, 0.01);
    float blur = clamp(max(abs(off) - 0.10, 0.0) * 1.25, 0.0, 1.0) * sign(off) * Lens.y;
    fragColor = vec4(col, Extra.x > 0.5 ? 1.0 : 0.5 + 0.5 * blur);
}
