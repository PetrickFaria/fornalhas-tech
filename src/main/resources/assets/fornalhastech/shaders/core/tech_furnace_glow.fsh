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
vec3 flowSample(vec2 uv) {
    vec4 current = textureLod(CurrentFrame, uv, 0.0);
    float next = textureLod(NextFrame, uv, 0.0).r;
    float shade = mix(current.r, next, glow.a);
    float attenuation = 1.0;
    #ifdef ACTIVE_GLOW
        float weight = smoothstep(FLOW_DARK_SHADE, FLOW_BRIGHT_SHADE, shade);
        attenuation = mix(FLOW_DARK_LUMINANCE, 1.0, weight);
        float approved = mix(0.82, 1.0, shade);
    #else
        float approved = mix(0.48, 1.0, shade);
    #endif
    return vec3(approved * current.a, attenuation * current.a, current.a);
}

vec3 cornerFlow(vec2 footprint, vec2 size) {
    // The visible opening is the unit square inside the padded corner quad.
    vec2 coord = texCoord + vec2(0.0, 3.0);
    vec2 halfPixel = max(footprint * 0.5, vec2(0.0001));
    vec2 overlap = min(coord + halfPixel, 1.0) - max(coord - halfPixel, 0.0);
    vec2 coverage = clamp(overlap / (2.0 * halfPixel), 0.0, 1.0);
    // The corner tile is shared with Iris. Interpolate between its texel
    // centers while retaining the analytic coverage of the recessed square.
    float cornerPixels = float(FLOW_CORNER_PIXELS);
    vec2 texel = clamp(coord * cornerPixels - 0.5, 0.0, cornerPixels - 1.0);
    vec2 first = floor(texel);
    vec2 next = min(first + 1.0, cornerPixels - 1.0);
    float tileSize = size.x;
    vec2 origin = vec2((tileSize - cornerPixels) / 2.0 + 0.5)
            + vec2(0.0, float(FLOW_PANELS) * tileSize);
    vec3 top = mix(flowSample((origin + first) / size),
            flowSample((origin + vec2(next.x, first.y)) / size), fract(texel.x));
    vec3 bottom = mix(flowSample((origin + vec2(first.x, next.y)) / size),
            flowSample((origin + next) / size), fract(texel.x));
    return mix(top, bottom, fract(texel.y)) * (coverage.x * coverage.y);
}

vec3 panelFlow(vec2 dx, vec2 dy, vec2 size) {
    vec2 footprint = (abs(dx) + abs(dy)) * size;
    if (max(footprint.x, footprint.y) <= 1.0) {
        return flowSample(texCoord);
    }
    // Keep the original nearest texels up close; integrate coverage over
    // the pixel footprint once the pixel covers several texture texels.
    const float faces = float(FLOW_TILES);
    float row = clamp(floor(texCoord.y * faces), 0.0, float(FLOW_PANELS) - 1.0);
    vec2 low = vec2(0.0, row / faces) + 0.5 / size;
    vec2 high = vec2(1.0, (row + 1.0) / faces) - 0.5 / size;
    vec3 flow = vec3(0.0);
    for (int y = 0; y < 4; ++y) {
        for (int x = 0; x < 4; ++x) {
            vec2 offset = (vec2(x, y) + 0.5) / 4.0 - 0.5;
            flow += flowSample(clamp(texCoord + offset.x * dx + offset.y * dy, low, high));
        }
    }
    return flow / 16.0;
}

#ifdef ACTIVE_GLOW
vec3 attenuateSrgb(vec3 srgb, float attenuation) {
    vec3 linear = mix(pow((srgb + 0.055) / 1.055, vec3(2.4)), srgb / 12.92,
            lessThanEqual(srgb, vec3(0.04045))) * attenuation;
    return mix(1.055 * pow(linear, vec3(1.0 / 2.4)) - 0.055, linear * 12.92,
            lessThanEqual(linear, vec3(0.0031308)));
}
#endif

void main() {
    vec2 dx = dFdx(texCoord);
    vec2 dy = dFdy(texCoord);
    vec2 size = vec2(textureSize(CurrentFrame, 0));
    vec3 flow = texCoord.y < 0.0 ? cornerFlow(abs(dx) + abs(dy), size) : panelFlow(dx, dy, size);
    if (flow.z == 0.0) discard;
    vec3 rgb = glow.rgb * (flow.x / flow.z);
    #ifdef ACTIVE_GLOW
        if (flow.y < flow.z) rgb = attenuateSrgb(rgb, flow.y / flow.z);
    #endif
    vec4 color = vec4(rgb, flow.z) * ColorModulator;
    fragColor = apply_fog(color, sphericalDistance, cylindricalDistance,
            FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
