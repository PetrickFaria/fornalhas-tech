package br.com.petrick.fornalhastech.item;

import br.com.petrick.fornalhastech.blockentity.FuelWork;
import br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

public final class TechCoreItem extends Item {
    public TechCoreItem(Properties properties) {
        super(properties);
    }

    public static MutableComponent speedTooltip(int coreTier) {
        return Component.translatable("tooltip.fornalhastech.cooking_speed", FuelWork.speedMultiplier(coreTier));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> lines, TooltipFlag flag) {
        lines.accept(speedTooltip(TechFurnaceEntity.coreTier(stack)).withStyle(ChatFormatting.GRAY));
    }
}
