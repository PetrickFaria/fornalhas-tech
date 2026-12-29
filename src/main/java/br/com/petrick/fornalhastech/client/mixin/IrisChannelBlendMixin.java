package br.com.petrick.fornalhastech.client.mixin;

import com.mojang.blaze3d.opengl.GlCommandEncoder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import br.com.petrick.fornalhastech.client.IrisChannelBlend;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GlCommandEncoder.class)
abstract class IrisChannelBlendMixin {
    @Shadow private RenderPipeline lastPipeline;

    @Inject(method = "trySetup", at = @At("RETURN"), order = 1100)
    private void fornalhastech$useChannelCoverage(CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ()) {
            IrisChannelBlend.apply(lastPipeline);
        }
    }
}
