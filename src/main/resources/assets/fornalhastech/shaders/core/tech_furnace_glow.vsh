#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:fog.glsl>

in vec3 Position;
in vec2 UV0;
in ivec2 UV2;
in vec4 Color;

uniform sampler2D Sampler2;

out vec2 texCoord;
flat out vec4 glow;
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
    texCoord = UV0;
    // The lightmap controls only intensity, so the lens keeps its selected hue.
    vec3 light = texelFetch(Sampler2, UV2 / 16, 0).rgb;
    float intensity = all(equal(UV2, ivec2(240))) ? 1.0 : dot(light, vec3(0.2126, 0.7152, 0.0722));
    glow = vec4(Color.rgb * intensity, Color.a);
    sphericalDistance = fog_spherical_distance(Position);
    cylindricalDistance = fog_cylindrical_distance(Position);
}
