package br.com.petrick.fornalhastech;

import br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity;
import br.com.petrick.fornalhastech.blockentity.FurnaceSlots;
import net.neoforged.neoforge.transfer.item.ItemResource;
import br.com.petrick.fornalhastech.item.TechUpgradeItem.Category;
import br.com.petrick.fornalhastech.item.TechUpgradeItem.Tier;
import br.com.petrick.fornalhastech.registry.ModBlocks;
import br.com.petrick.fornalhastech.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
        int[] percent = {5, 10, 15, 20, 25, 50};
        int[] capacity = {12_500, 25_000, 50_000, 75_000, 100_000, 150_000};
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

    @Test
    void storageUpgradesKeepAllSlotsAndRejectUnsafeDowngrades(MinecraftServer server) {
        var furnace = newFurnace();
        assertEquals(1, furnace.storageSlots(FurnaceSlots.INPUT));
        for (Tier tier : Tier.values()) {
            furnace.setItem(UPGRADE_SLOT, new ItemStack(ModItems.upgrade(Category.STORAGE, tier).get()));
            int count = tier.ordinal() + 2;
            assertEquals(count, furnace.storageSlots(FurnaceSlots.INPUT));
            assertEquals(count, furnace.storageSlots(FurnaceSlots.OUTPUT));
            assertEquals(Math.max(1, count / 2), furnace.storageSlots(FurnaceSlots.FUEL));
        }

        for (int lane = 0; lane < FurnaceSlots.MAX_BANK_SIZE; lane++) {
            furnace.setItem(FurnaceSlots.index(FurnaceSlots.INPUT, lane), new ItemStack(Items.RAW_IRON, 64));
            if (lane < furnace.storageSlots(FurnaceSlots.FUEL)) {
                furnace.setItem(FurnaceSlots.index(FurnaceSlots.FUEL, lane), new ItemStack(Items.COAL, 64));
            }
            furnace.setItem(FurnaceSlots.index(FurnaceSlots.OUTPUT, lane), new ItemStack(Items.IRON_INGOT, 64));
        }

        var restored = newFurnace();
        load(server, restored, furnace.saveWithoutMetadata(server.registryAccess()));
        assertEquals(7, restored.storageSlots(FurnaceSlots.INPUT));
        for (int slot = 0; slot < FurnaceSlots.COUNT; slot++) {
            assertTrue(ItemStack.matches(furnace.getItem(slot), restored.getItem(slot)), "slot " + slot);
        }
        assertTrue(restored.removeItem(UPGRADE_SLOT, 1).isEmpty());
        assertTrue(restored.removeItemNoUpdate(UPGRADE_SLOT).isEmpty());
        try (var transaction = Transaction.openRoot()) {
            var installed = ItemResource.of(restored.getItem(UPGRADE_SLOT));
            assertEquals(0, restored.itemHandler().extract(UPGRADE_SLOT, installed, 1, transaction));
        }
        var iron = new ItemStack(ModItems.upgrade(Category.STORAGE, Tier.IRON).get());
        restored.setItem(UPGRADE_SLOT, iron);
        assertEquals(7, restored.storageSlots(FurnaceSlots.INPUT));
        for (int lane = 1; lane < FurnaceSlots.MAX_BANK_SIZE; lane++) {
            for (int group = FurnaceSlots.INPUT; group <= FurnaceSlots.OUTPUT; group++) {
                int kept = group == FurnaceSlots.FUEL ? 1 : 3;
                if (lane >= kept) restored.removeItem(FurnaceSlots.index(group, lane), 64);
            }
        }
        restored.setItem(UPGRADE_SLOT, iron);
        assertEquals(3, restored.storageSlots(FurnaceSlots.INPUT));
        assertArrayEquals(new int[]{0, 7, 10}, restored.getSlotsForFace(Direction.UP));
        assertArrayEquals(new int[]{1}, restored.getSlotsForFace(Direction.NORTH));
        assertArrayEquals(new int[]{2, 9, 12}, restored.getSlotsForFace(Direction.DOWN));
        assertFalse(restored.canTakeItemThroughFace(7, restored.getItem(7), Direction.DOWN));
        assertTrue(restored.canTakeItemThroughFace(9, restored.getItem(9), Direction.DOWN));
        assertEquals(64, restored.getItem(FurnaceSlots.index(FurnaceSlots.INPUT, 1)).getCount());
        assertFalse(restored.canPlaceItem(FurnaceSlots.index(FurnaceSlots.INPUT, 3), new ItemStack(Items.RAW_IRON)));
    }

    @Test
    void keepsLegacyFuelFromClosedSlotsUntilItCanBeRecovered(MinecraftServer server) {
        var furnace = newFurnace();
        furnace.setItem(UPGRADE_SLOT, new ItemStack(ModItems.upgrade(Category.STORAGE, Tier.IRON).get()));
        furnace.setItem(FurnaceSlots.index(FurnaceSlots.FUEL, 0), new ItemStack(Items.COAL, 64));
        int closed = FurnaceSlots.index(FurnaceSlots.FUEL, 1);
        furnace.setItem(closed, new ItemStack(Items.CHARCOAL, 37));
        var saved = furnace.saveWithoutMetadata(server.registryAccess());
        var migrated = newFurnace();
        load(server, migrated, saved);
        assertTrue(migrated.getItem(closed).isEmpty());
        assertEquals(64, migrated.getItem(FurnaceSlots.FUEL).getCount());
        var migratedTag = migrated.saveWithoutMetadata(server.registryAccess());
        assertEquals(37, migratedTag.getListOrEmpty("FuelOverflow").getCompoundOrEmpty(0).getIntOr("count", 0));
        load(server, migrated, migratedTag);
        assertEquals(1, migrated.saveWithoutMetadata(server.registryAccess()).getListOrEmpty("FuelOverflow").size());
    }

    private static TechFurnaceEntity newFurnace() {
        return new TechFurnaceEntity(BlockPos.ZERO, ModBlocks.TECH_FURNACE.get().defaultBlockState());
    }

    private static void load(MinecraftServer server, TechFurnaceEntity furnace, CompoundTag data) {
        furnace.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, server.registryAccess(), data));
    }
}
