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
            float inputLeft = left(INPUT, 0, size, size);
            float inputRight = left(INPUT, size - 1, size, size) + FRAME;
            float fuelLeft = left(FUEL, 0, fuelSize, size);
            float fuelRight = left(FUEL, fuelSize - 1, fuelSize, size) + FRAME;
            assertEquals(inputLeft + inputRight, fuelLeft + fuelRight);
            assertEquals(6, BANK_FIRE_Y - (bankSlotY(INPUT, 0, size) - INSET + FRAME));
            assertEquals(6, bankSlotY(FUEL, 0, fuelSize) - INSET - (BANK_FIRE_Y + 14));
            for (int lane = 1; lane < size; lane++) {
                assertEquals(3, left(INPUT, lane, size, size) - left(INPUT, lane - 1, size, size) - FRAME);
            }
            for (int lane = 0; lane < fuelSize; lane++) {
                float first = left(INPUT, 2 * lane, size, size);
                float second = left(INPUT, 2 * lane + 1, size, size);
                float expectedFuel = size % 2 == 0 ? (first + second) / 2 : second;
                assertEquals(expectedFuel, left(FUEL, lane, fuelSize, size));
            }

            var rowSizes = expectedRows.get(size - 2);
            int lane = 0;
            float outputTop = bankSlotY(OUTPUT, 0, size) - INSET;
            float outputLeft = left(OUTPUT, 0, size, size);
            float outputRight = left(OUTPUT, rowSizes.getFirst() - 1, size, size) + FRAME;
            float previousBottom = 57;
            for (int rowSize : rowSizes) {
                float top = bankSlotY(OUTPUT, lane, size) - INSET;
                if (lane > 0) assertEquals(3, top - previousBottom);
                else assertTrue(top > previousBottom);
                assertEquals(outputLeft + outputRight,
                        left(OUTPUT, lane, size, size) + left(OUTPUT, lane + rowSize - 1, size, size) + FRAME);
                for (int column = 0; column < rowSize; column++, lane++) {
                    assertEquals(top, bankSlotY(OUTPUT, lane, size) - INSET);
                    if (column > 0) {
                        assertEquals(3, left(OUTPUT, lane, size, size) - left(OUTPUT, lane - 1, size, size) - FRAME);
                    }
                }
                previousBottom = top + FRAME;
            }
            assertEquals(size, lane);
            assertTrue(previousBottom <= 123);
            assertEquals(outputTop + previousBottom, 2 * BANK_ARROW_Y + 16);
            float arrowLeft = bankArrowX(size) + 1;
            float arrowRight = bankArrowX(size) + 23;
            assertEquals(arrowLeft - inputRight, outputLeft - arrowRight);
            assertTrue(arrowLeft - inputRight >= 3);
            assertEquals(WIDTH, inputLeft + outputRight);
            assertTrue(inputLeft >= 8);
            assertTrue(WIDTH - outputRight >= 8);
        }
    }

    private static float left(int group, int lane, int groupSize, int inputSize) {
        return bankSlotX(group, lane, groupSize, inputSize) - INSET;
    }
}
