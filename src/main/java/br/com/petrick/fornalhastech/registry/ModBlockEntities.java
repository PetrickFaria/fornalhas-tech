package br.com.petrick.fornalhastech.registry;
import br.com.petrick.fornalhastech.FornalhasTech;
import br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
public class ModBlockEntities {
 public static final DeferredRegister<BlockEntityType<?>> TYPES=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,FornalhasTech.MODID);
 public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TechFurnaceEntity>> TECH_FURNACE=TYPES.register("tech_furnace",()->new BlockEntityType<>(TechFurnaceEntity::new, ModBlocks.TECH_FURNACE.get()));
}
