package br.com.petrick.fornalhastech;

import br.com.petrick.fornalhastech.registry.ModBlockEntities;
import br.com.petrick.fornalhastech.registry.ModBlocks;
import br.com.petrick.fornalhastech.registry.ModItems;
import br.com.petrick.fornalhastech.registry.ModMenus;
import br.com.petrick.fornalhastech.registry.ModParticles;
import br.com.petrick.fornalhastech.network.ModNetwork;
import br.com.petrick.fornalhastech.config.GeneratorConfig;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

@Mod(FornalhasTech.MODID)
public class FornalhasTech {
    public static final String MODID = "fornalhastech";
    public FornalhasTech(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, GeneratorConfig.SPEC);
        ModBlocks.BLOCKS.register(bus); ModItems.ITEMS.register(bus);
        ModBlockEntities.TYPES.register(bus); ModMenus.TYPES.register(bus);
        ModParticles.TYPES.register(bus);
        bus.addListener(ModNetwork::register);
        bus.addListener(ModItems::populateCreativeTabs);
        bus.addListener(FornalhasTech::registerCapabilities);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Item.BLOCK, ModBlockEntities.TECH_FURNACE.get(),
                (furnace, side) -> furnace.itemHandler(side));
        event.registerBlockEntity(Capabilities.Energy.BLOCK, ModBlockEntities.TECH_FURNACE.get(),
                (furnace, side) -> furnace.energyHandler());
    }
}

