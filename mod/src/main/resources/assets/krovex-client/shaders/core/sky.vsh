#version 330

// Krovex sky layers built from shapes. Clouds and haze roll and change shape where they are (a slow flow pushes every point
// along the sphere) instead of the whole sky turning. ModelOffset.z = how far in radians (0 = this layer stands still),
// TextureMat[3].x = seconds of animation.

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
in vec4 Color;

out vec4 vertexColor;

void main() {
    vec3 p = Position;
    float amount = ModelOffset.z;
    if (amount > 0.0) {
        float r = length(p);
        vec3 d = p / r;
        float t = TextureMat[3].x;
        vec3 q = d * 3.1;
        vec3 flow = vec3(
            sin(q.y * 1.7 + t * 0.21) + 0.6 * sin(q.z * 2.9 - t * 0.33 + 1.3),
            0.6 * sin(q.z * 1.9 + t * 0.27 + 2.1) + 0.4 * sin(q.x * 3.1 - t * 0.38),
            sin(q.x * 1.5 - t * 0.24 + 4.2) + 0.6 * sin(q.y * 2.7 + t * 0.30 + 0.7));
        flow -= d * dot(d, flow);
        p = normalize(d + flow * amount * smoothstep(0.0, 0.22, abs(d.y))) * r;
    }
    gl_Position = ProjMat * ModelViewMat * vec4(p, 1.0);
    vertexColor = Color;
}
