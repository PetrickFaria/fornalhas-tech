package br.com.petrick.fornalhastech.menu;

import br.com.petrick.fornalhastech.blockentity.FurnaceSlots;

/** Logical pixels: never scale item rendering or slot hit boxes. Fits 320x240 GUI space. */
public final class TechFurnaceLayout {
    private TechFurnaceLayout() {}
    public static final int WIDTH = 248, HEIGHT = 226;
    public static final int INPUT_X = 92, INPUT_Y = 62, FUEL_Y = 98;
    public static final int OUTPUT_X = 152, OUTPUT_Y = 80;
    public static final int CHARGE_X = 140, GENERATOR_ARROW_X = 112, GENERATOR_SLOT_Y = 67;
    public static final int ENERGY_BAR_Y = 89, ENERGY_BAR_WIDTH = 158, ENERGY_BAR_HEIGHT = 16;
    public static final int ENERGY_LABEL_Y = 108;
    public static final int SPECIAL_X = 44, SPECIAL_Y = 24, SPECIAL_STEP = 72;
    public static final int LABEL_Y = 44;
    public static final int INVENTORY_X = 44, INVENTORY_Y = 142, HOTBAR_Y = 200;
    public static final int INVENTORY_TITLE_Y = 130;
    public static final int FIRE_X = 93, FIRE_Y = 82, ARROW_X = 116, ARROW_Y = 80;
    public static final int BANK_LABEL_Y = 59, BANK_SLOT_Y = 69, SLOT_STEP = 18;
    public static final int BANK_FIRE_X = 80, BANK_ARROW_X = 149;

    public static int bankCenterX(int group) {
        return switch (group) {
            case FurnaceSlots.FUEL -> 50;
            case FurnaceSlots.INPUT -> WIDTH / 2;
            default -> 198;
        };
    }

    public static int bankSlotX(int group, int lane, int size) {
        int center = bankCenterX(group) - 8;
        if (lane == size - 1 && (size & 1) == 1) return center;
        return center + (lane % 2 * SLOT_STEP) - SLOT_STEP / 2;
    }

    public static int bankSlotY(int lane) {
        return BANK_SLOT_Y + lane / 2 * SLOT_STEP;
    }

    public static int bankCenterY(int size) {
        return BANK_SLOT_Y + ((size + 1) / 2 - 1) * SLOT_STEP / 2 + 8;
    }

    public static final int BUTTON_X = 227, BUTTON_Y = 5;
}
