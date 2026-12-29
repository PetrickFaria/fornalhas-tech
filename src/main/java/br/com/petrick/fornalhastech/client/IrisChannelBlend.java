package br.com.petrick.fornalhastech.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.irisshaders.iris.gl.blending.BlendMode;
import net.irisshaders.iris.gl.blending.BlendModeOverride;
import org.lwjgl.opengl.GL11;

public final class IrisChannelBlend {
    private IrisChannelBlend() {}

    public static void apply(RenderPipeline pipeline) {
        if ((pipeline == IrisGlowAtlas.EMISSIVE_PIPELINE || pipeline == IrisGlowAtlas.ACTIVE_EMISSIVE_PIPELINE)
                && IrisGlowAtlas.shadersActive()) {
            // Replace Iris's additive blend for this draw. Iris restores the state when the pass closes.
            ShaderBlend.ALPHA.apply();
        } else if (pipeline == IrisGlowAtlas.ACTIVE_RADIANCE_PIPELINE && IrisGlowAtlas.shadersActive()) {
            ShaderBlend.RADIANCE.apply();
        }
    }

    private static final class ShaderBlend {
        private static final BlendModeOverride ALPHA = new BlendModeOverride(new BlendMode(
                GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA));
        private static final BlendModeOverride RADIANCE = new BlendModeOverride(new BlendMode(
                GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE));
    }
}
