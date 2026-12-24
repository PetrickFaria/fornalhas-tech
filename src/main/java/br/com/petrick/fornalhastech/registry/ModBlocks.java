package br.com.petrick.fornalhastech.registry;

import br.com.petrick.fornalhastech.FornalhasTech;
import br.com.petrick.fornalhastech.block.FurnaceLightLevel;
import br.com.petrick.fornalhastech.block.TechFurnaceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(FornalhasTech.MODID);
    public static final DeferredBlock<TechFurnaceBlock> TECH_FURNACE = BLOCKS.registerBlock(
            "tech_furnace", TechFurnaceBlock::new, properties -> properties
                    .mapColor(MapColor.METAL)
                    .strength(3.5F)
                    .sound(SoundType.METAL)
                    .isRedstoneConductor((state, level, pos) -> true)
                    .lightLevel(state -> FurnaceLightLevel.get(
                            state.getValue(TechFurnaceBlock.VISUAL_COLOR), state.getValue(TechFurnaceBlock.LIT))));
}
