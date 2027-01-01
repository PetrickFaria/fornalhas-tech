package br.com.petrick.fornalhastech.client;

import static br.com.petrick.fornalhastech.menu.TechFurnaceLayout.*;
import br.com.petrick.fornalhastech.item.TechCoreItem;
import br.com.petrick.fornalhastech.menu.TechFurnaceMenu;
import br.com.petrick.fornalhastech.blockentity.FurnaceSlots;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.world.inventory.Slot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.ChatFormatting;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;

public class TechFurnaceScreen extends AbstractContainerScreen<TechFurnaceMenu> {
    private static final Identifier FURNACE_SPRITES = Identifier.fromNamespaceAndPath("fornalhastech", "textures/gui/furnace_indicators.png");
    private static final Identifier SLOT_HIGHLIGHT_BACK = Identifier.withDefaultNamespace("container/slot_highlight_back");
    private static final Identifier SLOT_HIGHLIGHT_FRONT = Identifier.withDefaultNamespace("container/slot_highlight_front");
    private static final String[] SLOT_LABELS = {"Núcleo", "Especialização", "Aprimorador"};
    static final int[] COLORS = {0xFF000000, 0xFFE83E3E, 0xFFE8EFF1, 0xFFFFC844, 0xFF43D878, 0xFF42D8ED, 0xFFAD704A, 0xFFE9864C};
    private NumberFormat energyNumbers;

    public TechFurnaceScreen(TechFurnaceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = WIDTH;
        imageHeight = HEIGHT;
        inventoryLabelY = 999;
    }

    @Override protected void init() {
        super.init();
        String language = minecraft.getLanguageManager().getSelected();
        energyNumbers = NumberFormat.getIntegerInstance(Locale.forLanguageTag(language.replace('_', '-')));
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        // Same metallic panel, now with independent full-size sections.
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFFB8BCC0);
        frame(graphics, 0, 0, imageWidth, imageHeight, 0xFF252A2E);
        frame(graphics, 1, 1, imageWidth - 2, imageHeight - 2, 0xFFE0E3E5);
        frame(graphics, 4, 20, imageWidth - 8, 35, 0xFF858C91);
        graphics.fill(leftPos + 5, topPos + 57, leftPos + imageWidth - 5, topPos + 58, 0xFF575F65);
        graphics.fill(leftPos + 5, topPos + 123, leftPos + imageWidth - 5, topPos + 124, 0xFF575F65);
        frame(graphics, BUTTON_X, BUTTON_Y, 14, 14, menu.getAccentColor());
        String pGlyph = "P";
        int pX = leftPos + BUTTON_X + Math.round((14 - font.width(pGlyph)) / 2.0F) + 1;
        int pY = topPos + BUTTON_Y + Math.round((14 - font.lineHeight) / 2.0F);
        graphics.drawString(font, pGlyph, pX, pY, 0xFF17191B, false);

        // Keep frames and items at the same position while retaining the native slot size.
        boolean colored = menu.getCoreTier() > 0;
        int selected = Math.max(0, Math.min(COLORS.length - 1, menu.getVisualColorIndex()));
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            if (!slot.isActive()) continue;
            var offset = TechFurnaceMenu.slotOffset(slot);
            if (!offset.isZero()) graphics.pose().pushMatrix().translate(screenOffset(offset.x()), screenOffset(offset.y()));
            if (i == 3) specialSlot(graphics, slot.x - 1, slot.y - 1, 0xFF43D878);
            else if (i == 4) specialSlot(graphics, slot.x - 1, slot.y - 1, 0xFFFFC844);
            else if (i == 5) specialSlot(graphics, slot.x - 1, slot.y - 1, 0xFFE83E3E);
            else nativeSlot(graphics, slot.x - 1, slot.y - 1);
            if (colored && (FurnaceSlots.group(slot.index) >= 0 || slot.index == FurnaceSlots.CHARGE)) {
                frame(graphics, slot.x - 1, slot.y - 1, 18, 18, COLORS[selected]);
            }
            if (!offset.isZero()) graphics.pose().popMatrix();
        }

        if (menu.isGenerating()) {
            renderGenerator(graphics);
            return;
        }

        int inputSize = menu.storageSlots(FurnaceSlots.INPUT);
        boolean expanded = inputSize > 1;
        float arrowX = expanded ? bankArrowX(inputSize) : ARROW_X;
        int arrowY = expanded ? BANK_ARROW_Y : ARROW_Y;
        int flameRows = menu.getBurnProgress();
        int activeFuelLane = menu.getActiveFuelLane();
        for (int lane = 0; lane < menu.storageSlots(FurnaceSlots.FUEL); lane++) {
            Slot fuel = menu.getSlot(FurnaceSlots.index(FurnaceSlots.FUEL, lane));
            float fireX = expanded ? fuel.x + TechFurnaceMenu.slotOffset(fuel).x() + 1 : FIRE_X;
            int fireY = expanded ? BANK_FIRE_Y : FIRE_Y;
            sprite(graphics, fireX, fireY, 56, 36, 14, 14);
            if (lane == activeFuelLane && flameRows > 0) sprite(graphics, fireX, fireY + 14 - flameRows,
                    176, 14 - flameRows, 14, flameRows);
        }
        sprite(graphics, arrowX, arrowY, 79, 34, 24, 16);
        int progress = menu.getCookProgress();
        if (progress > 0) sprite(graphics, arrowX, arrowY, 176, 14, progress, 16);
        if (menu.getCarried().isEmpty()
                && inside(mouseX, mouseY, leftPos + arrowX, topPos + arrowY, 24, 16)) {
            graphics.setTooltipForNextFrame(TechCoreItem.speedTooltip(menu.getCoreTier()), mouseX, mouseY);
        }
    }

    private void renderGenerator(GuiGraphics graphics) {
        sprite(graphics, GENERATOR_ARROW_X, GENERATOR_SLOT_Y, 79, 34, 24, 16);
        if (menu.getStoredEnergy() > 0) sprite(graphics, GENERATOR_ARROW_X, GENERATOR_SLOT_Y, 176, 14, 24, 16);
        int barLeft = (imageWidth - ENERGY_BAR_WIDTH) / 2;
        int x = leftPos + barLeft;
        int y = topPos + ENERGY_BAR_Y;
        int width = ENERGY_BAR_WIDTH;
        graphics.fill(x, y, x + width, y + ENERGY_BAR_HEIGHT, 0xFF381D24);
        frame(graphics, barLeft, ENERGY_BAR_Y, width, ENERGY_BAR_HEIGHT, 0xFF474A4D);
        frame(graphics, barLeft + 1, ENERGY_BAR_Y + 1, width - 2, ENERGY_BAR_HEIGHT - 2, 0xFFDADEE1);
        int capacity = menu.getEnergyCapacity();
        int fill = capacity == 0 ? 0
                : (int) Math.min(width - 4, (long) (width - 4) * menu.getStoredEnergy() / capacity);
        if (fill > 0) {
            graphics.fill(x + 2, y + 2, x + 2 + fill, y + ENERGY_BAR_HEIGHT - 2, 0xFFCB2238);
            graphics.fill(x + 2, y + 2, x + 2 + fill, y + 4, 0xFFFF525C);
        }
        String percent = menu.getEnergyPercent() + "%";
        int textHeight = font.lineHeight - 1; // The digits and percent sign use seven pixels, plus the shadow.
        int textTop = y + (ENERGY_BAR_HEIGHT - textHeight) / 2;
        graphics.drawString(font, percent, x + (width - font.width(percent)) / 2, textTop, 0xFFFFFFFF, true);
    }

    private void sprite(GuiGraphics graphics, float x, int y, int u, int v, int w, int h) {
        int wholeX = (int) x;
        if (x != wholeX) graphics.pose().pushMatrix().translate(screenOffset(x - wholeX), 0);
        graphics.blit(RenderPipelines.GUI_TEXTURED, FURNACE_SPRITES, leftPos + wholeX, topPos + y, u, v, w, h, 256, 256);
        if (x != wholeX) graphics.pose().popMatrix();
    }

    // Align fills and textured quads to the same physical pixel at odd GUI scales.
    private float screenOffset(float offset) {
        int scale = minecraft.getWindow().getGuiScale();
        return (int) (offset * scale) / (float) scale;
    }

    @Override protected void renderSlot(GuiGraphics graphics, Slot slot, int mouseX, int mouseY) {
        var offset = TechFurnaceMenu.slotOffset(slot);
        if (offset.isZero()) {
            super.renderSlot(graphics, slot, mouseX, mouseY);
            return;
        }
        graphics.pose().pushMatrix().translate(screenOffset(offset.x()), screenOffset(offset.y()));
        if (slot == hoveredSlot) graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_HIGHLIGHT_BACK, slot.x - 4, slot.y - 4, 24, 24);
        super.renderSlot(graphics, slot, mouseX, mouseY);
        if (slot == hoveredSlot) graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_HIGHLIGHT_FRONT, slot.x - 4, slot.y - 4, 24, 24);
        graphics.pose().popMatrix();
    }

    @Override protected boolean isHovering(int x, int y, int w, int h, double mouseX, double mouseY) {
        if (w == 16 && h == 16) {
            for (int index = 0; index < FurnaceSlots.COUNT; index++) {
                Slot slot = menu.getSlot(index);
                if (slot.x == x && slot.y == y && slot.isActive()) {
                    var offset = TechFurnaceMenu.slotOffset(slot);
                    return super.isHovering(x, y, w, h, mouseX - screenOffset(offset.x()), mouseY - screenOffset(offset.y()));
                }
            }
        }
        return super.isHovering(x, y, w, h, mouseX, mouseY);
    }

    private void nativeSlot(GuiGraphics graphics, int x, int y) {
        graphics.fill(leftPos + x, topPos + y, leftPos + x + 18, topPos + y + 18, 0xFF373737);
        graphics.fill(leftPos + x + 1, topPos + y + 1, leftPos + x + 18, topPos + y + 18, 0xFFFFFFFF);
        graphics.fill(leftPos + x + 1, topPos + y + 1, leftPos + x + 17, topPos + y + 17, 0xFF8B8B8B);
    }

    private void specialSlot(GuiGraphics graphics, int x, int y, int interiorColor) {
        graphics.fill(leftPos + x + 1, topPos + y + 1, leftPos + x + 17, topPos + y + 17, interiorColor);
        frame(graphics, x, y, 18, 18, 0xFF000000);
    }

    private void frame(GuiGraphics graphics, int x, int y, int width, int height, int color) {
        graphics.fill(leftPos + x, topPos + y, leftPos + x + width, topPos + y + 1, color);
        graphics.fill(leftPos + x, topPos + y + height - 1, leftPos + x + width, topPos + y + height, color);
        graphics.fill(leftPos + x, topPos + y, leftPos + x + 1, topPos + y + height, color);
        graphics.fill(leftPos + x + width - 1, topPos + y, leftPos + x + width, topPos + y + height, color);
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        Component title = Component.translatable(menu.isGenerating()
                ? "container.fornalhastech.generator" : "container.fornalhastech.tech_furnace");
        graphics.drawString(font, title, (imageWidth - font.width(title)) / 2, 6, 0xFF17191B, false);
        for (int i = 0; i < SLOT_LABELS.length; i++) {
            graphics.drawString(font, SLOT_LABELS[i], SPECIAL_X + 8 + i * SPECIAL_STEP - font.width(SLOT_LABELS[i]) / 2, LABEL_Y, 0xFF252A2E, false);
        }
        if (menu.isGenerating()) {
            Component energy = Component.translatable("container.fornalhastech.generator.energy",
                    energyNumbers.format(menu.getStoredEnergy()), energyNumbers.format(menu.getEnergyCapacity()));
            graphics.drawString(font, energy, (imageWidth - font.width(energy)) / 2, ENERGY_LABEL_Y, 0xFF581420, false);
        }
        graphics.drawString(font, Component.translatable("container.inventory"), INVENTORY_X, INVENTORY_TITLE_Y, 0xFF33383B, false);
    }

    @Override protected List<Component> getTooltipFromContainerItem(ItemStack item) {
        List<Component> tooltip = super.getTooltipFromContainerItem(item);
        if (hoveredSlot == null || hoveredSlot.index != FurnaceSlots.UPGRADE || !menu.hasItemsInExpandedSlots()) {
            return tooltip;
        }
        var withWarning = new ArrayList<>(tooltip);
        withWarning.add(Component.translatable("container.fornalhastech.storage.empty_slots").withStyle(ChatFormatting.YELLOW));
        return withWarning;
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (menu.updateProcessingSlotPositions() && !quickCraftSlots.isEmpty()) {
            var positioned = quickCraftSlots.stream().map(slot -> menu.getSlot(slot.index)).toList();
            quickCraftSlots.clear();
            quickCraftSlots.addAll(positioned);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fillGradient(0, 0, width, height, 0xC0101010, 0xD0101010);
        renderBg(graphics, partialTick, mouseX, mouseY);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 && inside(event.x(), event.y(), leftPos + BUTTON_X, topPos + BUTTON_Y, 14, 14)) {
            Minecraft.getInstance().setScreen(new TechFurnaceCustomizationScreen(menu));
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private static boolean inside(double x, double y, double left, int top, int width, int height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }
}

