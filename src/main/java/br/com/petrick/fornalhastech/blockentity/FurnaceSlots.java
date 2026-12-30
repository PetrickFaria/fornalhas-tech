package br.com.petrick.fornalhastech.blockentity;

import br.com.petrick.fornalhastech.item.TechUpgradeItem;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

public final class FurnaceSlots {
    public static final int INPUT = 0, FUEL = 1, OUTPUT = 2;
    public static final int CORE = 3, MODULE = 4, UPGRADE = 5, CHARGE = 6;
    public static final int BASE_COUNT = 7, MAX_BANK_SIZE = 6;
    private static final int BANKS = 3;
    public static final int COUNT = BASE_COUNT + (MAX_BANK_SIZE - 1) * BANKS;

    private FurnaceSlots() {}

    public static int index(int group, int lane) {
        return lane == 0 ? group : BASE_COUNT + (lane - 1) * BANKS + group;
    }

    public static int group(int index) {
        if (index >= BASE_COUNT && index < COUNT) return (index - BASE_COUNT) % BANKS;
        return index >= INPUT && index <= OUTPUT ? index : -1;
    }

    public static int lane(int index) {
        return index < BASE_COUNT ? 0 : 1 + (index - BASE_COUNT) / BANKS;
    }

    public static int bankSize(ItemStack installed) {
        var upgrade = TechUpgradeItem.of(installed);
        return upgrade != null ? upgrade.storageSlots() : 1;
    }

    public static boolean fitsUpgrade(Container inventory, ItemStack replacement) {
        int firstClosed = index(INPUT, bankSize(replacement));
        for (int i = firstClosed; i < COUNT; i++) {
            if (!inventory.getItem(i).isEmpty()) return false;
        }
        return true;
    }
}
