package br.com.petrick.fornalhastech.client;

import br.com.petrick.fornalhastech.FornalhasTech;
import br.com.petrick.fornalhastech.registry.ModMenus;
import br.com.petrick.fornalhastech.registry.ModBlocks;
import br.com.petrick.fornalhastech.block.TechFurnaceBlock;
import br.com.petrick.fornalhastech.registry.ModParticles;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

@EventBusSubscriber(modid = FornalhasTech.MODID, value = Dist.CLIENT)
public class ClientEvents {
    @SubscribeEvent
    public static void registerRenderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(br.com.petrick.fornalhastech.registry.ModBlockEntities.TECH_FURNACE.get(),
                TechFurnaceEnergyRenderer::new);
    }

    @SubscribeEvent
    public static void registerRenderPipelines(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(TechFurnaceEnergyRenderer.GLOW_PIPELINE);
        event.registerPipeline(TechFurnaceEnergyRenderer.ACTIVE_GLOW_PIPELINE);
        if (ModList.get().isLoaded("iris")) {
            IrisGlowAtlas.registerPipeline(event);
        }
    }

    @SubscribeEvent
    public static void registerBlockColors(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tintIndex) -> {
            if (tintIndex != 0 && tintIndex != 1) return 0xFFFFFFFF;
            int color = state.getValue(TechFurnaceBlock.CORE) ? state.getValue(TechFurnaceBlock.VISUAL_COLOR) : 0;
            return state.getValue(TechFurnaceBlock.LIT)
                    ? TechFurnaceEnergyRenderer.activeGlowColor(color) : TechFurnaceEnergyRenderer.glowColor(color);
        }, ModBlocks.TECH_FURNACE.get());
    }

    @SubscribeEvent
    public static void registerParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.TECH_FLAME.get(), TechFlameParticleProvider::new);
    }

    @SubscribeEvent
    public static void registerMenuScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.TECH_FURNACE.get(), TechFurnaceScreen::new);
    }
}


