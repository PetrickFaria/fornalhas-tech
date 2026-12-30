package br.com.petrick.fornalhastech.client;

final class EnergyFlowContrast {
    static final float DARK_LUMINANCE = 0.75F;
    private static final double SHADERPACK_BASE_GAIN = 180.0 / 255.0;

    private EnergyFlowContrast() {}

    static int[] irisRamp(IrisGlowAtlas.Shading shading) {
        int[] ramp = new int[256];
        double baseRadiance = Math.pow(SHADERPACK_BASE_GAIN, 1.5);
        for (int shade = 0; shade < ramp.length; shade++) {
            double light = shade / 255.0;
            double linear = DARK_LUMINANCE + (1.0 - DARK_LUMINANCE) * light;
            // Encode the emissive passes for the eyes program's radiance transform.
            double sample = switch (shading) {
                case IDLE -> 1.055 * Math.pow(linear, 1.0 / 2.4) - 0.055;
                case ACTIVE -> Math.pow(baseRadiance + (1.0 - baseRadiance) * light, 2.0 / 3.0);
                case DARK_RADIANCE -> Math.pow(1.0 - light, 2.0 / 3.0);
            };
            ramp[shade] = (int) Math.round(255 * sample);
        }
        return ramp;
    }

    // The same HDR attenuation can yield different display contrast after tone
    // mapping. These are the per-color corrections for the moving bands.
    static int shaderpackDarkRadiance(int colorIndex) {
        return switch (colorIndex) {
            case 1 -> 31;
            case 2 -> 32;
            case 3 -> 52;
            case 4 -> 36;
            case 5 -> 46;
            case 6 -> 92;
            case 7 -> 60;
            default -> 0;
        };
    }
}
