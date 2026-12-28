#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:fog.glsl>

uniform sampler2D CurrentFrame;
uniform sampler2D NextFrame;

in vec2 texCoord;
flat in vec4 glow;
in float sphericalDistance;
in float cylindricalDistance;
out vec4 fragColor;

// Identical masks in both frames. Weight the shade by coverage before filtering
// so transparent texels cannot darken the channels at a distance.
vec2 flowSample(vec2 uv) {
    vec4 current = textureLod(CurrentFrame, uv, 0.0);
    float next = textureLod(NextFrame, uv, 0.0).r;
    float shade = mix(current.r, next, glow.a);
    return vec2(mix(0.48, 1.0, shade) * current.a, current.a);
}

vec2 cornerFlow(vec2 footprint, vec2 size) {
    // The visible opening is the unit square inside the padded corner quad.
    vec2 coord = texCoord + vec2(0.0, 3.0);
    vec2 halfPixel = max(footprint * 0.5, vec2(0.0001));
    vec2 overlap = min(coord + halfPixel, 1.0) - max(coord - halfPixel, 0.0);
    vec2 coverage = clamp(overlap / (2.0 * halfPixel), 0.0, 1.0);
    return flowSample(vec2(8.5, 7.5) / size) * (coverage.x * coverage.y);
}

vec2 panelFlow(vec2 dx, vec2 dy, vec2 size) {
    vec2 footprint = (abs(dx) + abs(dy)) * size;
    if (max(footprint.x, footprint.y) <= 1.0) {
        return flowSample(texCoord);
    }
    // Keep the original nearest texels up close; integrate coverage over
    // the pixel footprint once the pixel covers several texture texels.
    const float faces = 5.0;
    float row = clamp(floor(texCoord.y * faces), 0.0, faces - 1.0);
    vec2 low = vec2(0.0, row / faces) + 0.5 / size;
    vec2 high = vec2(1.0, (row + 1.0) / faces) - 0.5 / size;
    vec2 flow = vec2(0.0);
    for (int y = 0; y < 4; ++y) {
        for (int x = 0; x < 4; ++x) {
            vec2 offset = (vec2(x, y) + 0.5) / 4.0 - 0.5;
            flow += flowSample(clamp(texCoord + offset.x * dx + offset.y * dy, low, high));
        }
    }
    return flow / 16.0;
}

void main() {
    vec2 dx = dFdx(texCoord);
    vec2 dy = dFdy(texCoord);
    vec2 size = vec2(textureSize(CurrentFrame, 0));
    vec2 flow = texCoord.y < 0.0 ? cornerFlow(abs(dx) + abs(dy), size) : panelFlow(dx, dy, size);
    if (flow.y == 0.0) discard;
    vec4 color = vec4(glow.rgb * (flow.x / flow.y), flow.y) * ColorModulator;
    fragColor = apply_fog(color, sphericalDistance, cylindricalDistance,
            FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
