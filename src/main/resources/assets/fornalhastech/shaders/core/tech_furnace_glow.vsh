#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:fog.glsl>

in vec3 Position;
in vec2 UV0;
in vec4 Color;

out vec2 texCoord;
flat out vec4 glow;
flat out float minimumBrightness;
out float sphericalDistance;
out float cylindricalDistance;

void main() {
    vec4 viewPosition = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPosition;
    if (gl_Position.w > 0.125) {
        // Allow a few more depth steps for the light inset at long range.
        // Cap the shift to 1/16 block in view space and keep the projected
        // shape in place so other blocks still occlude it.
        vec4 nearer = ProjMat * (viewPosition + vec4(0.0, 0.0, 1.0 / 16.0, 0.0));
        float maxShift = max(gl_Position.z / gl_Position.w - nearer.z / nearer.w, 0.0);
        float depthShift = min(maxShift, 48.0 / 16777216.0);
        gl_Position.z -= depthShift * gl_Position.w;
    }
    float lit = step(4.0, UV0.x);
    texCoord = vec2(UV0.x - lit * 8.0, UV0.y);
    minimumBrightness = mix(0.48, 0.80, lit);
    glow = Color;
    sphericalDistance = fog_spherical_distance(Position);
    cylindricalDistance = fog_cylindrical_distance(Position);
}
