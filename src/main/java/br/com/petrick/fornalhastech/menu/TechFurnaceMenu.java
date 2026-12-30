package br.com.petrick.fornalhastech.menu;

import br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity;
import br.com.petrick.fornalhastech.blockentity.FurnaceSlots;
import br.com.petrick.fornalhastech.registry.ModItems;
import br.com.petrick.fornalhastech.item.TechUpgradeItem;
import br.com.petrick.fornalhastech.item.TechUpgradeItem.Category;
import br.com.petrick.fornalhastech.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipePropertySet;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import static br.com.petrick.fornalhastech.menu.TechFurnaceLayout.*;
import static br.com.petrick.fornalhastech.blockentity.FurnaceSlots.*;
import static br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity.CHARGE_SLOT;
import static br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity.SLOT_COUNT;
import static br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity.UPGRADE_SLOT;

public class TechFurnaceMenu extends AbstractContainerMenu {
    private final Container furnace;
    private final Level level;
    private final BlockPos pos;
    private int syncedCook;
    private int activeFuelLane;
    private int syncedCookTotal = 200;
    private int syncedBurn;
    private int syncedBurnTotal;
    private int syncedColor;
    private int syncedTier;
    private int syncedEnergy;
    private int syncedCapacity;
    private ItemStack upgradeReplacement = ItemStack.EMPTY;
    private int positionedBankSize;
    private boolean positionedForGeneration;

    public TechFurnaceMenu(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
        this(id, inventory, data.readBlockPos());
    }

    private TechFurnaceMenu(int id, Inventory inventory, BlockPos pos) {
        this(id, inventory, find(inventory, pos), pos);
    }

    private static Container find(Inventory inventory, BlockPos pos) {
        BlockEntity entity = inventory.player.level().getBlockEntity(pos);
        return entity instanceof TechFurnaceEntity ? (TechFurnaceEntity) entity : new SimpleContainer(SLOT_COUNT);
    }

    public TechFurnaceMenu(int id, Inventory inventory, Container container, BlockPos pos) {
        super(ModMenus.TECH_FURNACE.get(), id);
        this.furnace = container;
        this.level = inventory.player.level();
        this.pos = pos;

        addSlot(new ProcessingSlot(INPUT, INPUT_X, INPUT_Y));
        addSlot(new ProcessingSlot(FUEL, INPUT_X, FUEL_Y));
        addSlot(new ProcessingSlot(OUTPUT, OUTPUT_X, OUTPUT_Y));
        addSlot(new Slot(container, 3, SPECIAL_X, SPECIAL_Y) {
            @Override public int getMaxStackSize() { return 1; }
            @Override public boolean mayPlace(ItemStack stack) { return isCore(stack); }
        });
        addSlot(new Slot(container, 4, SPECIAL_X + SPECIAL_STEP, SPECIAL_Y) {
            @Override public int getMaxStackSize() { return 1; }
            @Override public boolean mayPlace(ItemStack stack) { return isModule(stack); }
        });
        addSlot(new Slot(container, UPGRADE_SLOT, SPECIAL_X + 2 * SPECIAL_STEP, SPECIAL_Y) {
            @Override public int getMaxStackSize() { return 1; }
            @Override public boolean mayPlace(ItemStack stack) {
                return TechUpgradeItem.of(stack) != null && FurnaceSlots.fitsUpgrade(furnace, stack);
            }
            @Override public boolean mayPickup(Player player) {
                return FurnaceSlots.fitsUpgrade(furnace, upgradeReplacement);
            }
        });
        addSlot(new ModeSlot(container, CHARGE_SLOT, CHARGE_X, GENERATOR_SLOT_Y, true) {
            @Override public int getMaxStackSize() { return 1; }
            @Override public boolean mayPlace(ItemStack stack) {
                return isActive() && TechFurnaceEntity.isRechargeable(stack);
            }
        });

        for (int slot = BASE_COUNT; slot < SLOT_COUNT; slot++) {
            addSlot(new ProcessingSlot(slot, 0, 0));
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, INVENTORY_X + col * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, INVENTORY_X + col * 18, HOTBAR_Y));
        for (int i = 0; i < 11; i++) addDataSlot(dataSlot(i));
    }

    public record SlotOffset(float x, float y) {
        private static final SlotOffset NONE = new SlotOffset(0, 0);

        public boolean isZero() { return x == 0 && y == 0; }
    }

    public static SlotOffset slotOffset(Slot slot) {
        return slot instanceof ProcessingSlot processing ? processing.offset : SlotOffset.NONE;
    }

    private final class ProcessingSlot extends Slot {
        private final int group;
        private final int lane;
        private final SlotOffset offset;

        private ProcessingSlot(int index, float x, float y) {
            super(furnace, index, (int) x, (int) y);
            group = FurnaceSlots.group(index);
            lane = FurnaceSlots.lane(index);
            offset = new SlotOffset(x - this.x, y - this.y);
        }

        @Override public boolean isActive() {
            return lane < storageSlots(group) && (group == FUEL || !isGenerating());
        }

        @Override public boolean isHighlightable() {
            // The screen renders the same highlight at the fractional position.
            return offset.isZero();
        }

        @Override public boolean mayPickup(Player player) { return isActive(); }

        @Override public boolean mayPlace(ItemStack stack) {
            if (!isActive()) return false;
            return switch (group) {
                case INPUT -> !isComponent(stack);
                case FUEL -> isFuel(stack);
                default -> false;
            };
        }

        @Override public void onTake(Player player, ItemStack stack) {
            if (group == OUTPUT && furnace instanceof TechFurnaceEntity entity) entity.awardPendingExperience(player);
            super.onTake(player, stack);
        }
    }

    public int storageSlots(int group) { return FurnaceSlots.bankSize(furnace.getItem(UPGRADE_SLOT), group); }

    public boolean hasItemsInExpandedSlots() { return !FurnaceSlots.fitsUpgrade(furnace, ItemStack.EMPTY); }

    /** Change client positions while keeping every inventory and packet index stable. */
    public boolean updateProcessingSlotPositions() {
        int inputSize = storageSlots(INPUT);
        boolean generating = isGenerating();
        if (positionedBankSize == inputSize && positionedForGeneration == generating) return false;
        positionedBankSize = inputSize;
        positionedForGeneration = generating;
        for (int index = 0; index < SLOT_COUNT; index++) {
            int group = FurnaceSlots.group(index);
            if (group < 0) continue;
            int lane = FurnaceSlots.lane(index);
            float x = group == OUTPUT ? OUTPUT_X : INPUT_X;
            float y = switch (group) {
                case INPUT -> INPUT_Y;
                case FUEL -> generating ? GENERATOR_SLOT_Y : FUEL_Y;
                default -> OUTPUT_Y;
            };
            if (inputSize > 1 && lane < storageSlots(group)) {
                x = bankSlotX(group, lane, storageSlots(group), inputSize);
                y = bankSlotY(group, lane, storageSlots(group));
            }
            Slot current = getSlot(index);
            SlotOffset offset = slotOffset(current);
            if (current.x + offset.x() != x || current.y + offset.y() != y) {
                Slot positioned = new ProcessingSlot(index, x, y);
                positioned.index = index;
                slots.set(index, positioned);
            }
        }
        return true;
    }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (slot != UPGRADE_SLOT) {
            super.clicked(slot, button, type, player);
            return;
        }

        ItemStack replacement = switch (type) {
            case PICKUP -> getCarried();
            case SWAP -> button >= 0 && (button < 9 || button == 40)
                    ? player.getInventory().getItem(button) : ItemStack.EMPTY;
            default -> ItemStack.EMPTY;
        };
        if (!replacement.isEmpty() && TechUpgradeItem.of(replacement) == null) {
            super.clicked(slot, button, type, player);
            return;
        }
        if ((type == ClickType.PICKUP || type == ClickType.SWAP || type == ClickType.QUICK_MOVE
                || type == ClickType.THROW) && !FurnaceSlots.fitsUpgrade(furnace, replacement)) {
            if (!level.isClientSide()) {
                player.displayClientMessage(Component.translatable("container.fornalhastech.storage.empty_slots"), true);
            }
            return;
        }
        upgradeReplacement = replacement;
        try {
            super.clicked(slot, button, type, player);
        } finally {
            upgradeReplacement = ItemStack.EMPTY;
        }
    }

    private class ModeSlot extends Slot {
        private final boolean generatorOnly;

        ModeSlot(Container container, int index, int x, int y, boolean generatorOnly) {
            super(container, index, x, y);
            this.generatorOnly = generatorOnly;
        }

        @Override public boolean isActive() { return isGenerating() == generatorOnly; }
        @Override public boolean mayPickup(Player player) { return isActive() && super.mayPickup(player); }
    }

    public boolean isGenerating() {
        var upgrade = TechUpgradeItem.of(furnace.getItem(UPGRADE_SLOT));
        return upgrade != null && upgrade.category() == Category.GENERATOR;
    }

    private DataSlot dataSlot(int index) {
        return new DataSlot() {
            @Override public int get() {
                if (level.isClientSide()) {
                    return switch (index) {
                        case 0 -> syncedCook;
                        case 1 -> syncedCookTotal;
                        case 2 -> syncedBurn;
                        case 3 -> syncedBurnTotal;
                        case 4 -> syncedColor;
                        case 5 -> syncedTier;
                        case 6 -> syncedEnergy & 0xffff;
                        case 7 -> syncedEnergy >>> 16;
                        case 8 -> syncedCapacity & 0xffff;
                        case 9 -> syncedCapacity >>> 16;
                        default -> activeFuelLane;
                    };
                }
                if (furnace instanceof TechFurnaceEntity entity) {
                    return switch (index) {
                        case 0 -> entity.getCookTime();
                        case 1 -> entity.getCookTotal();
                        case 2 -> entity.getBurnTime();
                        case 3 -> entity.getBurnTotal();
                        case 4 -> entity.getVisualColorIndex();
                        case 5 -> entity.coreTier();
                        case 6 -> entity.energyHandler().getAmountAsInt() & 0xffff;
                        case 7 -> entity.energyHandler().getAmountAsInt() >>> 16;
                        case 8 -> entity.energyHandler().getCapacityAsInt() & 0xffff;
                        case 9 -> entity.energyHandler().getCapacityAsInt() >>> 16;
                        default -> entity.getActiveFuelLane();
                    };
                }
                return 0;
            }

            @Override public void set(int value) {
                switch (index) {
                    case 0 -> syncedCook = value;
                    case 1 -> syncedCookTotal = value;
                    case 2 -> syncedBurn = value;
                    case 3 -> syncedBurnTotal = value;
                    case 4 -> syncedColor = value;
                    case 5 -> syncedTier = value;
                    case 6 -> syncedEnergy = (syncedEnergy & 0xffff0000) | (value & 0xffff);
                    case 7 -> syncedEnergy = (syncedEnergy & 0xffff) | (value << 16);
                    case 8 -> syncedCapacity = (syncedCapacity & 0xffff0000) | (value & 0xffff);
                    case 9 -> syncedCapacity = (syncedCapacity & 0xffff) | (value << 16);
                    default -> activeFuelLane = value;
                }
            }
        };
    }

    public int getActiveFuelLane() { return Math.min(activeFuelLane, storageSlots(FUEL) - 1); }
    public int getStoredEnergy() { return syncedEnergy; }
    public int getEnergyCapacity() { return syncedCapacity; }
    public int getEnergyPercent() {
        return syncedCapacity == 0 ? 0 : (int) Math.min(100, 100L * syncedEnergy / syncedCapacity);
    }
    public int getCookProgress() { return syncedCookTotal <= 0 ? 0 : (int) Math.min(24, syncedCook * 24L / syncedCookTotal); }
    public int getBurnProgress() { return syncedBurnTotal <= 0 || syncedBurn <= 0 ? 0 : (int) Math.min(14, (syncedBurn * 14L + syncedBurnTotal - 1) / syncedBurnTotal); }
    public int getVisualColorIndex() { return syncedColor; }
    public int getCoreTier() { return syncedTier; }
    public BlockPos getBlockPos() { return pos; }

    public int getAccentColor() {
        return br.com.petrick.fornalhastech.block.TechFurnaceBlock.getTechnologyColor(syncedColor);
    }

    public void setVisualColorIndex(int color) {
        if (furnace instanceof TechFurnaceEntity entity) entity.setVisualColorIndex(color);
    }

    private static boolean isCore(ItemStack stack) {
        return TechFurnaceEntity.coreTier(stack) > 0;
    }

    private static boolean isModule(ItemStack stack) {
        return stack.is(ModItems.MODULE_BLAST_FURNACE.get()) || stack.is(ModItems.MODULE_SMOKER.get());
    }

    private static boolean isComponent(ItemStack stack) { return isCore(stack) || isModule(stack) || TechUpgradeItem.of(stack) != null; }

    @Override public boolean stillValid(Player player) { return furnace.stillValid(player); }

    private RecipeType<? extends AbstractCookingRecipe> recipeType() {
        return TechFurnaceEntity.recipeType(furnace.getItem(4));
    }

    private boolean isProcessable(ItemStack stack) {
        var type = recipeType();
        if (level instanceof ServerLevel server) {
            return server.recipeAccess().getRecipeFor(type, new SingleRecipeInput(stack), server).isPresent();
        }
        // The client receives ingredient sets, while the server evaluates the full recipe.
        var input = type == RecipeType.BLASTING ? RecipePropertySet.BLAST_FURNACE_INPUT
                : type == RecipeType.SMOKING ? RecipePropertySet.SMOKER_INPUT : RecipePropertySet.FURNACE_INPUT;
        return level.recipeAccess().propertySet(input).test(stack);
    }

    private boolean isFuel(ItemStack stack) { return stack.getBurnTime(isGenerating() ? RecipeType.SMELTING : recipeType(), level.fuelValues()) > 0; }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot source = slots.get(index);
        if (source == null || !source.hasItem() || !source.isActive() || !source.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = source.getItem();
        ItemStack original = stack.copy();

        if (index < SLOT_COUNT) {
            if (!moveItemStackTo(stack, SLOT_COUNT, slots.size(), true)) return ItemStack.EMPTY;
        } else if (isCore(stack)) {
            if (!moveItemStackTo(stack, 3, 4, false)) return ItemStack.EMPTY;
        } else if (isModule(stack)) {
            if (!moveItemStackTo(stack, 4, 5, false)) return ItemStack.EMPTY;
        } else if (TechUpgradeItem.of(stack) != null) {
            if (!moveItemStackTo(stack, UPGRADE_SLOT, UPGRADE_SLOT + 1, false)) return ItemStack.EMPTY;
        } else if (isGenerating()) {
            if (TechFurnaceEntity.isRechargeable(stack)) moveItemStackTo(stack, CHARGE_SLOT, CHARGE_SLOT + 1, false);
            if (!stack.isEmpty() && isFuel(stack)) moveToBank(stack, FUEL);
            if (stack.getCount() == original.getCount()) return ItemStack.EMPTY;
        } else {
            // Both moves use the actual destination limits, including when Stackpack is loaded.
            if (isProcessable(stack)) moveToBank(stack, INPUT);
            if (!stack.isEmpty() && isFuel(stack)) moveToBank(stack, FUEL);
            if (stack.getCount() == original.getCount()) return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) source.set(ItemStack.EMPTY);
        else source.setChanged();
        if (FurnaceSlots.group(index) == OUTPUT) source.onTake(player, original);
        return original;
    }

    private void moveToBank(ItemStack stack, int group) {
        // Fill matching slots across the entire bank before claiming empty ones.
        for (int pass = 0; pass < 2 && !stack.isEmpty(); pass++) {
            for (int lane = 0; lane < storageSlots(group) && !stack.isEmpty(); lane++) {
                int index = FurnaceSlots.index(group, lane);
                Slot slot = getSlot(index);
                if (slot.hasItem() == (pass == 0) && slot.mayPlace(stack)) {
                    moveItemStackTo(stack, index, index + 1, false);
                }
            }
        }
    }
}
