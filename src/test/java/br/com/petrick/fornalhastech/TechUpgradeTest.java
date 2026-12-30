package br.com.petrick.fornalhastech;

import br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity;
import br.com.petrick.fornalhastech.item.TechUpgradeItem.Category;
import br.com.petrick.fornalhastech.item.TechUpgradeItem.Tier;
import br.com.petrick.fornalhastech.registry.ModBlocks;
import br.com.petrick.fornalhastech.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.TagValueInput;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity.UPGRADE_SLOT;
import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(EphemeralTestServerProvider.class)
class TechUpgradeTest {
    @Test
    void tierValuesAndCommonOreTagsMatchTheUpgradeRules(MinecraftServer server) {
        int[] percent = {10, 15, 20, 25, 50};
        int[] capacity = {25_000, 50_000, 75_000, 100_000, 150_000};
        for (Tier tier : Tier.values()) {
            assertEquals(percent[tier.ordinal()], ModItems.upgrade(Category.FUEL, tier).get().percent());
            assertEquals(percent[tier.ordinal()], ModItems.upgrade(Category.MINERAL, tier).get().percent());
            assertEquals(capacity[tier.ordinal()], ModItems.upgrade(Category.GENERATOR, tier).get().capacity());
        }
        assertTrue(TechFurnaceEntity.mineralBonusEligible(new ItemStack(Items.RAW_COPPER), new ItemStack(Items.COPPER_INGOT)));
        assertTrue(TechFurnaceEntity.mineralBonusEligible(new ItemStack(Items.RAW_IRON), new ItemStack(Items.IRON_INGOT)));
        assertFalse(TechFurnaceEntity.mineralBonusEligible(new ItemStack(Items.IRON_ORE), new ItemStack(Items.IRON_INGOT)));
        assertFalse(TechFurnaceEntity.mineralBonusEligible(new ItemStack(Items.OAK_LOG), new ItemStack(Items.CHARCOAL)));
        assertFalse(TechFurnaceEntity.mineralBonusEligible(new ItemStack(Items.BEEF), new ItemStack(Items.COOKED_BEEF)));
    }

    @Test
    void inventoryAndEnergyPersistWithoutTruncationThroughATierDowngrade(MinecraftServer server) {
        var furnace = newFurnace();
        furnace.setItem(0, new ItemStack(Items.RAW_IRON, 17));
        furnace.setItem(1, new ItemStack(Items.COAL, 3));
        furnace.setItem(UPGRADE_SLOT, new ItemStack(ModItems.upgrade(Category.GENERATOR, Tier.NETHERITE).get()));
        CompoundTag saved = furnace.saveWithoutMetadata(server.registryAccess());
        saved.putInt("Energy", 120_000);
        saved.putLong("FuelEnergyPotential", 15_995);
        saved.putInt("GenerationRemainder", 123);
        saved.putLong("FuelUnits", 10_037);
        load(server, furnace, saved);

        assertTrue(furnace.isGenerating());
        assertEquals(120_000, furnace.energyHandler().getAmountAsLong());
        furnace.setItem(UPGRADE_SLOT, new ItemStack(ModItems.upgrade(Category.GENERATOR, Tier.IRON).get()));
        assertEquals(25_000, furnace.energyHandler().getCapacityAsLong());
        assertEquals(120_000, furnace.energyHandler().getAmountAsLong());
        furnace.removeItem(UPGRADE_SLOT, 1);
        assertFalse(furnace.isGenerating());
        try (var transaction = Transaction.openRoot()) {
            assertEquals(0, furnace.energyHandler().extract(100, transaction));
            assertEquals(0, furnace.energyHandler().insert(100, transaction));
        }

        var restored = newFurnace();
        CompoundTag stored = furnace.saveWithoutMetadata(server.registryAccess());
        load(server, restored, stored);
        assertEquals(17, restored.getItem(0).getCount());
        assertEquals(3, restored.getItem(1).getCount());
        assertEquals(120_000, restored.energyHandler().getAmountAsLong());
        assertEquals(15_995, stored.getLongOr("FuelEnergyPotential", -1));
        assertEquals(123, stored.getIntOr("GenerationRemainder", -1));
        assertEquals(10_037, stored.getLongOr("FuelUnits", -1));
    }

    private static TechFurnaceEntity newFurnace() {
        return new TechFurnaceEntity(BlockPos.ZERO, ModBlocks.TECH_FURNACE.get().defaultBlockState());
    }

    private static void load(MinecraftServer server, TechFurnaceEntity furnace, CompoundTag data) {
        furnace.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, server.registryAccess(), data));
    }
}
