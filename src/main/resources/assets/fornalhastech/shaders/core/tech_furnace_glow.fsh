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
vec2 flowSample(vec2 uv, float minimumBrightness) {
    vec4 current = textureLod(CurrentFrame, uv, 0.0);
    float next = textureLod(NextFrame, uv, 0.0).r;
    float shade = mix(current.r, next, glow.a);
    return vec2(mix(minimumBrightness, 1.0, shade) * current.a, current.a);
}

vec2 cornerFlow(vec2 footprint, vec2 size) {
    // The visible opening is the unit square inside the padded corner quad.
    vec2 coord = texCoord + vec2(0.0, 3.0);
    vec2 halfPixel = max(footprint * 0.5, vec2(0.0001));
    vec2 overlap = min(coord + halfPixel, 1.0) - max(coord - halfPixel, 0.0);
    vec2 coverage = clamp(overlap / (2.0 * halfPixel), 0.0, 1.0);
    // Match the flowing strip in IrisGlowAtlas. Interpolate between texel
    // centers to keep the moving highlight smooth on the larger square.
    float row = mix(7.0, 27.0, clamp(coord.y, 0.0, 1.0));
    float first = floor(row);
    vec2 a = flowSample(vec2(8.5, first + 0.5) / size, 0.48);
    vec2 b = flowSample(vec2(8.5, min(first + 1.0, 27.0) + 0.5) / size, 0.48);
    return mix(a, b, fract(row)) * (coverage.x * coverage.y);
}

vec2 panelFlow(vec2 dx, vec2 dy, vec2 size) {
    // Raise the darker phases of the channels without clipping their moving highlights.
    const float minimumBrightness = 0.76;
    vec2 footprint = (abs(dx) + abs(dy)) * size;
    if (max(footprint.x, footprint.y) <= 1.0) {
        return flowSample(texCoord, minimumBrightness);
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
            flow += flowSample(clamp(texCoord + offset.x * dx + offset.y * dy, low, high), minimumBrightness);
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
