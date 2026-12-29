package br.com.petrick.fornalhastech.client;

final class EnergyFlowContrast {
    // The moving shadows in the sheets reach values below 182. Every panel
    // reaches the dark plateau even when two adjacent frames are blended.
    static final float DARK_SHADE = 182F / 255F;
    static final float BRIGHT_SHADE = 235F / 255F;
    static final float DARK_LUMINANCE = 0.49F;
    // The Iris atlas is sampled as RGB by the shaderpack. Its HDR and tone
    // mapping stages need a different gain than the direct sRGB framebuffer.
    private static final float SHADERPACK_DARK_GAIN = 0.55F;

    private EnergyFlowContrast() {}

    static float brightWeight(float shade) {
        float transition = Math.clamp((shade - DARK_SHADE) / (BRIGHT_SHADE - DARK_SHADE), 0F, 1F);
        return transition * transition * (3F - 2F * transition);
    }

    static float shaderpackGain(float brightWeight) {
        return SHADERPACK_DARK_GAIN + (1F - SHADERPACK_DARK_GAIN) * brightWeight;
    }

    // Coverage of the supplemental HDR draw, calibrated against shaderpack
    // output luminance. It is confined to the moving bands by the atlas.
    static int shaderpackDarkRadiance(int colorIndex) {
        return switch (colorIndex) {
            case 2 -> 24;
            case 3 -> 47;
            case 4 -> 25;
            case 5 -> 41;
            case 6 -> 92;
            default -> 0;
        };
    }
}
