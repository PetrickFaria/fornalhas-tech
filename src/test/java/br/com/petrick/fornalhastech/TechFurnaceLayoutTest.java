package br.com.petrick.fornalhastech;

import org.junit.jupiter.api.Test;

import java.util.List;

import static br.com.petrick.fornalhastech.blockentity.FurnaceSlots.FUEL;
import static br.com.petrick.fornalhastech.blockentity.FurnaceSlots.INPUT;
import static br.com.petrick.fornalhastech.blockentity.FurnaceSlots.OUTPUT;
import static br.com.petrick.fornalhastech.menu.TechFurnaceLayout.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TechFurnaceLayoutTest {
    private static final int FRAME = 18;
    private static final int INSET = 1;

    @Test
    void storageTiersSpaceAndCenterTheNativeFrames() {
        var expectedRows = List.of(List.of(2), List.of(3), List.of(2, 2),
                List.of(3, 2), List.of(3, 3), List.of(3, 3, 1));
        for (int size = 2; size <= 7; size++) {
            int fuelSize = Math.max(1, size / 2);
            int inputLeft = left(INPUT, 0, size, size);
            int inputRight = left(INPUT, size - 1, size, size) + FRAME;
            int fuelLeft = left(FUEL, 0, fuelSize, size);
            int fuelRight = left(FUEL, fuelSize - 1, fuelSize, size) + FRAME;
            assertEquals(inputLeft + inputRight, fuelLeft + fuelRight);
            assertTrue(bankSlotY(INPUT, 0, size) - INSET + FRAME + 3 <= BANK_FIRE_Y);
            assertTrue(BANK_FIRE_Y + 14 + 3 <= bankSlotY(FUEL, 0, fuelSize) - INSET);
            checkSpacing(INPUT, size, size);
            checkSpacing(FUEL, fuelSize, size);

            var rowSizes = expectedRows.get(size - 2);
            int lane = 0;
            int outputTop = bankSlotY(OUTPUT, 0, size) - INSET;
            int outputLeft = left(OUTPUT, 0, size, size);
            int outputRight = left(OUTPUT, rowSizes.getFirst() - 1, size, size) + FRAME;
            int previousBottom = 57;
            for (int rowSize : rowSizes) {
                int top = bankSlotY(OUTPUT, lane, size) - INSET;
                assertTrue(top - previousBottom >= 3);
                assertEquals(outputLeft + outputRight,
                        left(OUTPUT, lane, size, size) + left(OUTPUT, lane + rowSize - 1, size, size) + FRAME);
                for (int column = 0; column < rowSize; column++, lane++) {
                    assertEquals(top, bankSlotY(OUTPUT, lane, size) - INSET);
                    if (column > 0) {
                        assertTrue(left(OUTPUT, lane, size, size) - left(OUTPUT, lane - 1, size, size) - FRAME >= 3);
                    }
                }
                previousBottom = top + FRAME;
            }
            assertEquals(size, lane);
            assertTrue(previousBottom <= 123);
            assertEquals(outputTop + previousBottom, 2 * BANK_ARROW_Y + 16);
            int arrowLeft = bankArrowX(size) + 1;
            int arrowRight = bankArrowX(size) + 23;
            assertEquals(arrowLeft - inputRight, outputLeft - arrowRight);
            assertTrue(arrowLeft - inputRight >= 3);
            assertEquals(WIDTH, inputLeft + outputRight);
        }
    }

    private static void checkSpacing(int group, int groupSize, int inputSize) {
        for (int lane = 1; lane < groupSize; lane++) {
            assertTrue(left(group, lane, groupSize, inputSize) - left(group, lane - 1, groupSize, inputSize) - FRAME >= 3);
        }
    }

    private static int left(int group, int lane, int groupSize, int inputSize) {
        return bankSlotX(group, lane, groupSize, inputSize) - INSET;
    }
}
