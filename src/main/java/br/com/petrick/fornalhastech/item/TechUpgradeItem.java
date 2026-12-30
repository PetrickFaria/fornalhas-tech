package br.com.petrick.fornalhastech.item;

import br.com.petrick.fornalhastech.config.GeneratorConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.Locale;
import java.util.function.Consumer;

public final class TechUpgradeItem extends Item {
    public enum Category {
        FUEL, MINERAL, GENERATOR, STORAGE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Tier {
        COPPER(5), IRON(10), GOLD(15), EMERALD(20), DIAMOND(25), NETHERITE(50);

        private final int percent;

        Tier(int percent) {
            this.percent = percent;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final Category category;
    private final Tier tier;

    public TechUpgradeItem(Properties properties, Category category, Tier tier) {
        super(properties);
        this.category = category;
        this.tier = tier;
    }

    public Category category() {
        return category;
    }

    public int percent() {
        return tier.percent;
    }

    public int capacity() {
        return GeneratorConfig.capacity(tier);
    }

    public int storageSlots() {
        return category == Category.STORAGE ? tier.ordinal() + 2 : 1;
    }

    public int fuelSlots() {
        return Math.max(1, storageSlots() / 2);
    }

    public static TechUpgradeItem of(ItemStack stack) {
        return stack.getItem() instanceof TechUpgradeItem upgrade ? upgrade : null;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> lines, TooltipFlag flag) {
        String key = "tooltip.fornalhastech.upgrade." + category.id();
        var info = category == Category.STORAGE
                ? Component.translatable(key, storageSlots(), fuelSlots(), storageSlots())
                : Component.translatable(key, category == Category.GENERATOR ? capacity() : percent());
        lines.accept(info.withStyle(ChatFormatting.GRAY));
    }
}
