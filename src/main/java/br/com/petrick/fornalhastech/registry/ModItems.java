package br.com.petrick.fornalhastech.registry;

import br.com.petrick.fornalhastech.FornalhasTech;
import br.com.petrick.fornalhastech.item.TechCoreItem;
import br.com.petrick.fornalhastech.item.TechUpgradeItem;
import br.com.petrick.fornalhastech.item.TechUpgradeItem.Category;
import br.com.petrick.fornalhastech.item.TechUpgradeItem.Tier;
import net.minecraft.core.BlockPos;
import java.util.EnumMap;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(FornalhasTech.MODID);
    public static final DeferredItem<BlockItem> TECH_FURNACE_ITEM = ITEMS.registerSimpleBlockItem(ModBlocks.TECH_FURNACE);
    public static final DeferredItem<Item> CORE_BASE = ITEMS.registerItem("core_base", TechCoreItem::new);
    public static final DeferredItem<Item> CORE_COPPER = ITEMS.registerItem("core_copper", TechCoreItem::new);
    public static final DeferredItem<Item> CORE_IRON = ITEMS.registerItem("core_iron", TechCoreItem::new);
    public static final DeferredItem<Item> CORE_GOLD = ITEMS.registerItem("core_gold", TechCoreItem::new);
    public static final DeferredItem<Item> CORE_EMERALD = ITEMS.registerItem("core_emerald", TechCoreItem::new);
    public static final DeferredItem<Item> CORE_DIAMOND = ITEMS.registerItem("core_diamond", TechCoreItem::new);
    public static final DeferredItem<Item> CORE_NETHERITE = ITEMS.registerItem("core_netherite", TechCoreItem::new);
    public static final DeferredItem<Item> MODULE_BLAST_FURNACE = ITEMS.registerItem("module_blast_furnace", FurnaceModuleItem::new);
    public static final DeferredItem<Item> MODULE_SMOKER = ITEMS.registerItem("module_smoker", FurnaceModuleItem::new);

    private static final EnumMap<Category, EnumMap<Tier, DeferredItem<TechUpgradeItem>>> UPGRADES = new EnumMap<>(Category.class);

    static {
        for (Category category : Category.values()) {
            var tiers = new EnumMap<Tier, DeferredItem<TechUpgradeItem>>(Tier.class);
            for (Tier tier : Tier.values()) {
                String name = "upgrade_" + category.id() + "_" + tier.id();
                tiers.put(tier, ITEMS.registerItem(name, properties -> new TechUpgradeItem(properties, category, tier)));
            }
            UPGRADES.put(category, tiers);
        }
    }

    public static DeferredItem<TechUpgradeItem> upgrade(Category category, Tier tier) {
        return UPGRADES.get(category).get(tier);
    }

    public static void populateCreativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(TECH_FURNACE_ITEM);
        }
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(CORE_BASE);
            event.accept(CORE_COPPER);
            event.accept(CORE_IRON);
            event.accept(CORE_GOLD);
            event.accept(CORE_EMERALD);
            event.accept(CORE_DIAMOND);
            event.accept(CORE_NETHERITE);
            event.accept(MODULE_BLAST_FURNACE);
            event.accept(MODULE_SMOKER);
            UPGRADES.values().forEach(tiers -> tiers.values().forEach(event::accept));
        }
    }

    private static final class FurnaceModuleItem extends Item {
        FurnaceModuleItem(Properties properties) {
            super(properties);
        }

        @Override
        public boolean doesSneakBypassUse(ItemStack stack, LevelReader level, BlockPos pos, Player player) {
            return level.getBlockState(pos).is(ModBlocks.TECH_FURNACE.get());
        }
    }
}
