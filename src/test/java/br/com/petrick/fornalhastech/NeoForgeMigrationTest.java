package br.com.petrick.fornalhastech;

import br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity;
import br.com.petrick.fornalhastech.item.TechUpgradeItem.Category;
import br.com.petrick.fornalhastech.item.TechUpgradeItem.Tier;
import br.com.petrick.fornalhastech.registry.ModBlocks;
import br.com.petrick.fornalhastech.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.level.storage.TagValueInput;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(EphemeralTestServerProvider.class)
class NeoForgeMigrationTest {
    @Test
    void craftsFurnaceAndModules(MinecraftServer server) {
        Item iron = Items.IRON_INGOT, dust = Items.REDSTONE;
        assertCrafts(server, "tech_furnace", ModItems.TECH_FURNACE_ITEM.get(),
                iron, Items.REDSTONE_BLOCK, iron, iron, Items.FURNACE, iron, iron, Items.COAL, iron);
        assertCrafts(server, "module_blast_furnace", ModItems.MODULE_BLAST_FURNACE.get(),
                iron, dust, iron, dust, Items.BLAST_FURNACE, dust, iron, dust, iron);
        assertCrafts(server, "module_smoker", ModItems.MODULE_SMOKER.get(),
                iron, dust, iron, dust, Items.SMOKER, dust, iron, dust, iron);
    }

    @Test
    void craftsAllSevenCoreTiers(MinecraftServer server) {
        Item iron = Items.IRON_INGOT, dust = Items.REDSTONE;
        Item base = ModItems.CORE_BASE.get();
        assertCrafts(server, "core_base", base, iron, dust, iron, dust, Items.REDSTONE_BLOCK, dust, iron, dust, iron);
        assertUpgrade(server, "core_copper", ModItems.CORE_COPPER.get(), base, Items.COPPER_BLOCK);
        assertUpgrade(server, "core_iron", ModItems.CORE_IRON.get(), ModItems.CORE_COPPER.get(), Items.IRON_BLOCK);
        assertUpgrade(server, "core_gold", ModItems.CORE_GOLD.get(), ModItems.CORE_IRON.get(), Items.GOLD_BLOCK);
        assertUpgrade(server, "core_emerald", ModItems.CORE_EMERALD.get(), ModItems.CORE_GOLD.get(), Items.EMERALD_BLOCK);
        assertUpgrade(server, "core_diamond", ModItems.CORE_DIAMOND.get(), ModItems.CORE_EMERALD.get(), Items.DIAMOND_BLOCK);
        assertSmithing(server, "core_netherite", ModItems.CORE_NETHERITE.get(), ModItems.CORE_DIAMOND.get());
    }

    @Test
    void loadsLegacyInventoryAndPreservesItOnRoundTrip(MinecraftServer server) {
        var registries = server.registryAccess();
        var old = new CompoundTag();
        var items = new ListTag();
        var ore = new CompoundTag();
        ore.putByte("Slot", (byte) 0);
        ore.putString("id", "minecraft:raw_iron");
        ore.putByte("Count", (byte) 12);
        items.add(ore);
        var core = new CompoundTag();
        core.putByte("Slot", (byte) 3);
        core.putString("id", "fornalhastech:core_gold");
        core.putByte("Count", (byte) 1);
        items.add(core);
        old.put("Items", items);
        old.putInt("Burn", 790);
        old.putInt("BurnTotal", 1600);
        old.putInt("Cook", 50);
        old.putInt("CookTotal", 200);
        old.putInt("Color", 2);
        old.putBoolean("ColorCustomized", true);

        var furnace = newFurnace();
        furnace.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, old));
        assertEquals(12, furnace.getItem(0).getCount());
        assertTrue(furnace.getItem(0).is(Items.RAW_IRON));
        assertEquals(3, furnace.coreTier());
        assertEquals(2, furnace.getVisualColorIndex());

        var reloaded = newFurnace();
        reloaded.loadWithComponents(TagValueInput.create(
                ProblemReporter.DISCARDING, registries, furnace.saveWithoutMetadata(registries)));
        assertEquals(12, reloaded.getItem(0).getCount());
        assertEquals(3, reloaded.coreTier());
        assertEquals(2, reloaded.getVisualColorIndex());
        assertEquals(790, reloaded.getBurnTime());
        assertEquals(1600, reloaded.getBurnTotal());
        assertEquals(50, reloaded.getCookTime());
    }

    @Test
    void automationLimitsSpecialSlotsAndRollsBackSimulations(MinecraftServer server) {
        var furnace = newFurnace();
        var handler = furnace.itemHandler();
        var core = ItemResource.of(new ItemStack(ModItems.CORE_GOLD.get()));
        var module = ItemResource.of(new ItemStack(ModItems.MODULE_SMOKER.get()));
        try (var transaction = Transaction.openRoot()) {
            assertEquals(0, handler.insert(0, core, 8, transaction));
            assertEquals(0, handler.insert(2, core, 8, transaction));
            assertEquals(0, handler.insert(5, core, 8, transaction));
            assertEquals(1, handler.insert(3, core, 8, transaction));
            assertEquals(1, handler.insert(4, module, 8, transaction));
        }
        assertEquals(0, furnace.coreTier());
        assertTrue(furnace.getItem(4).isEmpty());
        try (var transaction = Transaction.openRoot()) {
            assertEquals(1, handler.insert(3, core, 8, transaction));
            transaction.commit();
        }
        assertEquals(3, furnace.coreTier());
        assertEquals(3, furnace.getVisualColorIndex());
        furnace.setVisualColorIndex(6);
        assertEquals(3, furnace.getVisualColorIndex());
        furnace.setVisualColorIndex(2);
        assertEquals(2, furnace.getVisualColorIndex());
        try (var transaction = Transaction.openRoot()) {
            assertEquals(1, handler.extract(3, core, 1, transaction));
            transaction.commit();
        }
        assertEquals(0, furnace.getVisualColorIndex());
    }

    @Test
    void coreSwapsAndSavedSelectionsKeepTheCorrectColor(MinecraftServer server) {
        var cores = new Item[] {
                ModItems.CORE_BASE.get(), ModItems.CORE_IRON.get(), ModItems.CORE_GOLD.get(),
                ModItems.CORE_EMERALD.get(), ModItems.CORE_DIAMOND.get(), ModItems.CORE_NETHERITE.get()
        };
        var furnace = newFurnace();
        assertEquals(0, furnace.getVisualColorIndex());
        for (int i = cores.length - 1; i >= 0; i--) {
            furnace.setItem(3, new ItemStack(cores[i]));
            assertEquals(i + 1, furnace.getVisualColorIndex());
        }
        furnace.setItem(3, new ItemStack(cores[5]));
        for (int color = 0; color <= 6; color++) {
            furnace.setVisualColorIndex(color);
            assertEquals(color, furnace.getVisualColorIndex());
        }
        furnace.setItem(3, new ItemStack(cores[1]));
        assertEquals(2, furnace.getVisualColorIndex());
        furnace.setVisualColorIndex(1);
        furnace.setItem(3, new ItemStack(cores[4]));
        assertEquals(1, furnace.getVisualColorIndex());

        var registries = server.registryAccess();
        var saved = furnace.saveWithoutMetadata(registries);
        var reloaded = newFurnace();
        reloaded.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, saved));
        assertEquals(1, reloaded.getVisualColorIndex());
        saved.putInt("Color", 0);
        reloaded.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, saved));
        assertEquals(0, reloaded.getVisualColorIndex(), "Player-selected black");
        reloaded.setItem(3, new ItemStack(cores[0]));
        assertEquals(0, reloaded.getVisualColorIndex(), "Black stays selected across a compatible swap");
        saved.putBoolean("ColorCustomized", false);
        reloaded.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, saved));
        assertEquals(5, reloaded.getVisualColorIndex(), "Repair the black state stored by 1.0.43");
        reloaded.removeItem(3, 1);
        assertEquals(0, reloaded.getVisualColorIndex());
        reloaded.setItem(3, new ItemStack(cores[2]));
        assertEquals(3, reloaded.getVisualColorIndex());
    }

    @Test
    void craftsAllTwentyFourUpgrades(MinecraftServer server) {
        Item copper = Items.COPPER_INGOT, iron = Items.IRON_INGOT, dust = Items.REDSTONE;
        Item[] centers = {Items.COAL, Items.RAW_IRON, Items.REDSTONE_BLOCK, Items.CHEST};
        Item[] materials = {iron, Items.GOLD_INGOT, Items.EMERALD, Items.DIAMOND};
        for (Category category : Category.values()) {
            Item previous = ModItems.upgrade(category, Tier.COPPER).get();
            String prefix = "upgrade_" + category.id() + "_";
            assertChangedCraft(server, prefix + "copper", previous, dust, copper, dust, copper,
                    centers[category.ordinal()], copper, dust, copper, dust);
            for (Tier tier : Arrays.copyOfRange(Tier.values(), 1, Tier.NETHERITE.ordinal())) {
                Item result = ModItems.upgrade(category, tier).get();
                Item material = materials[tier.ordinal() - 1];
                assertChangedCraft(server, prefix + tier.id(), result, iron, material, iron,
                        material, previous, material, iron, material, iron);
                previous = result;
            }
            assertSmithing(server, prefix + "netherite", ModItems.upgrade(category, Tier.NETHERITE).get(), previous);
        }
    }

    @Test
    void copperDoesNotRenumberPreviouslySavedColors() {
        var furnace = newFurnace();
        furnace.setItem(3, new ItemStack(ModItems.CORE_COPPER.get()));
        assertEquals(7, furnace.getVisualColorIndex());
        furnace.setVisualColorIndex(2);
        assertEquals(7, furnace.getVisualColorIndex());
        furnace.setVisualColorIndex(1);
        assertEquals(1, furnace.getVisualColorIndex());
        furnace.setVisualColorIndex(7);
        furnace.setItem(3, new ItemStack(ModItems.CORE_IRON.get()));
        assertEquals(7, furnace.getVisualColorIndex());
        furnace.setItem(3, new ItemStack(ModItems.CORE_BASE.get()));
        assertEquals(1, furnace.getVisualColorIndex());
    }

    private static TechFurnaceEntity newFurnace() {
        return new TechFurnaceEntity(BlockPos.ZERO, ModBlocks.TECH_FURNACE.get().defaultBlockState());
    }

    private static void assertUpgrade(MinecraftServer server, String id, Item result, Item previous, Item material) {
        Item iron = Items.IRON_INGOT;
        assertChangedCraft(server, id, result, iron, material, iron, iron, previous, iron, iron, iron, iron);
    }

    private static void assertChangedCraft(MinecraftServer server, String id, Item result, Item... grid) {
        assertCrafts(server, id, result, grid);
        assertRecipeUnlock(server, id);
    }

    private static void assertRecipeUnlock(MinecraftServer server, String id) {
        var advancement = server.getAdvancements().get(Identifier.fromNamespaceAndPath(FornalhasTech.MODID, "recipes/" + id));
        assertNotNull(advancement, id);
        assertTrue(advancement.value().rewards().recipes().contains(
                ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath(FornalhasTech.MODID, id))), id);
    }

    private static void assertSmithing(MinecraftServer server, String id, Item result, Item base) {
        var key = ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath(FornalhasTech.MODID, id));
        var recipe = assertInstanceOf(SmithingTransformRecipe.class, server.getRecipeManager().byKey(key).orElseThrow().value());
        var template = new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
        var addition = new ItemStack(Items.NETHERITE_INGOT);
        var input = new SmithingRecipeInput(template, new ItemStack(base), addition);
        assertTrue(recipe.matches(input, null), id);
        assertFalse(recipe.matches(new SmithingRecipeInput(ItemStack.EMPTY, new ItemStack(base), addition), null), id);
        assertFalse(recipe.matches(new SmithingRecipeInput(template, new ItemStack(Items.DIAMOND), addition), null), id);
        var output = recipe.assemble(input, server.registryAccess());
        assertTrue(output.is(result), id);
        assertEquals(1, output.getCount(), id);
        assertRecipeUnlock(server, id);
    }

    private static void assertCrafts(MinecraftServer server, String id, Item result, Item... grid) {
        var key = ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath(FornalhasTech.MODID, id));
        var recipe = assertInstanceOf(ShapedRecipe.class, server.getRecipeManager().byKey(key).orElseThrow().value());
        var input = CraftingInput.of(3, 3, Arrays.stream(grid).map(ItemStack::new).toList());
        assertTrue(recipe.matches(input, null), id);
        var output = recipe.assemble(input, server.registryAccess());
        assertTrue(output.is(result), id);
        assertEquals(1, output.getCount(), id);
    }
}
