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
    public static final int BANK_LABEL_Y = 59, SLOT_STEP = 18;
    public static final int BANK_INPUT_CENTER = 76, BANK_OUTPUT_CENTER = 203;
    public static final int BANK_ARROW_X = 145, BANK_ARROW_Y = 87, BANK_FIRE_Y = 88;
    private static final int[][] OUTPUT_ROWS = {
        {}, {1}, {2}, {3}, {2, 2}, {1, 3, 1}, {3, 3}, {2, 3, 2}
    };

    public static int bankSlotX(int group, int lane, int size) {
        if (group == FurnaceSlots.INPUT) return centeredSlot(BANK_INPUT_CENTER, lane, size, SLOT_STEP);
        if (group == FurnaceSlots.FUEL) return centeredSlot(BANK_INPUT_CENTER, lane, size, 37);
        for (int rowSize : OUTPUT_ROWS[size]) {
            if (lane < rowSize) return centeredSlot(BANK_OUTPUT_CENTER, lane, rowSize, SLOT_STEP);
            lane -= rowSize;
        }
        throw new IndexOutOfBoundsException();
    }

    public static int bankSlotY(int group, int lane, int size) {
        if (group == FurnaceSlots.INPUT) return 69;
        if (group == FurnaceSlots.FUEL) return 105;
        int first = BANK_ARROW_Y - (OUTPUT_ROWS[size].length - 1) * SLOT_STEP / 2;
        for (int rowSize : OUTPUT_ROWS[size]) {
            if (lane < rowSize) return first;
            lane -= rowSize;
            first += SLOT_STEP;
        }
        throw new IndexOutOfBoundsException();
    }

    private static int centeredSlot(int center, int lane, int size, int spacing) {
        return center - 8 + (2 * lane - size + 1) * spacing / 2;
    }

    public static final int BUTTON_X = 227, BUTTON_Y = 5;
}
