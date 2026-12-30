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
    private static final int SLOT_FRAME = 18, SLOT_INSET = 1, SLOT_STEP = 20;
    private static final int BANK_SIDE_MARGIN = 8, BANK_MAX_ARROW_GAP = 10;
    // The arrow has one fully transparent column at each edge of its 24-pixel sprite.
    private static final int ARROW_TRANSPARENT_EDGE = 1, ARROW_VISIBLE_WIDTH = 22;
    public static final int BANK_ARROW_Y = 83, BANK_FIRE_Y = 84;
    private static final int[][] OUTPUT_ROWS = {
        {}, {1}, {2}, {3}, {2, 2}, {3, 2}, {3, 3}, {3, 3, 1}
    };

    public static float bankArrowX(int inputSize) {
        int gap = bankArrowGap(inputSize);
        return bankLeft(inputSize, gap) + rowWidth(inputSize) + gap - ARROW_TRANSPARENT_EDGE;
    }

    public static float bankSlotX(int group, int lane, int size, int inputSize) {
        int gap = bankArrowGap(inputSize);
        float left = bankLeft(inputSize, gap);
        if (group == FurnaceSlots.INPUT) {
            return left + lane * SLOT_STEP + SLOT_INSET;
        }
        if (group == FurnaceSlots.FUEL) {
            // For even input counts, use the midpoint of each pair. For odd counts, use every second input.
            float inputLane = 2 * lane + (inputSize % 2 == 0 ? 0.5F : 1);
            return left + inputLane * SLOT_STEP + SLOT_INSET;
        }
        float outputLeft = left + rowWidth(inputSize) + 2 * gap + ARROW_VISIBLE_WIDTH;
        int outputWidth = rowWidth(OUTPUT_ROWS[size][0]);
        for (int rowSize : OUTPUT_ROWS[size]) {
            if (lane < rowSize) return outputLeft + (outputWidth - rowWidth(rowSize)) / 2F + lane * SLOT_STEP + SLOT_INSET;
            lane -= rowSize;
        }
        throw new IndexOutOfBoundsException();
    }

    public static float bankSlotY(int group, int lane, int size) {
        if (group == FurnaceSlots.INPUT) return 61;
        if (group == FurnaceSlots.FUEL) return 105;
        float top = BANK_ARROW_Y - (OUTPUT_ROWS[size].length - 1) * SLOT_STEP / 2F;
        for (int rowSize : OUTPUT_ROWS[size]) {
            if (lane < rowSize) return top;
            lane -= rowSize;
            top += SLOT_STEP;
        }
        throw new IndexOutOfBoundsException();
    }

    private static int bankArrowGap(int size) {
        int available = WIDTH - bankWidthWithoutGaps(size) - 2 * BANK_SIDE_MARGIN;
        return Math.min(BANK_MAX_ARROW_GAP, available / 2);
    }

    private static float bankLeft(int size, int gap) {
        return (WIDTH - bankWidthWithoutGaps(size) - 2 * gap) / 2F;
    }

    private static int bankWidthWithoutGaps(int size) {
        return rowWidth(size) + ARROW_VISIBLE_WIDTH + rowWidth(OUTPUT_ROWS[size][0]);
    }

    private static int rowWidth(int size) {
        return SLOT_FRAME + (size - 1) * SLOT_STEP;
    }

    public static final int BUTTON_X = 227, BUTTON_Y = 5;
}
