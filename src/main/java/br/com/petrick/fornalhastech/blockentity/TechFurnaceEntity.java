package br.com.petrick.fornalhastech.blockentity;

import br.com.petrick.fornalhastech.block.TechFurnaceBlock;
import br.com.petrick.fornalhastech.menu.TechFurnaceMenu;
import br.com.petrick.fornalhastech.item.TechUpgradeItem;
import br.com.petrick.fornalhastech.item.TechUpgradeItem.Category;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import br.com.petrick.fornalhastech.registry.ModBlockEntities;
import br.com.petrick.fornalhastech.registry.ModItems;
import com.mojang.serialization.Dynamic;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class TechFurnaceEntity extends BlockEntity implements Container, MenuProvider {
    private final FurnaceItemHandler itemHandler = new FurnaceItemHandler();
    private final NonNullList<ItemStack> items = itemHandler.inventory();
    public static final int UPGRADE_SLOT = 5;
    public static final int CHARGE_SLOT = 6;
    public static final int SLOT_COUNT = 7;
    private static final int FUEL_SCALE = 100;
    private final FurnaceGenerator generator = new FurnaceGenerator(this);
    private long fuelUnits;
    private ItemStack mineralBonus = ItemStack.EMPTY;
    private int burnTotal;
    private int cook;
    private int cookTotal = 200;
    private int color;
    private boolean colorCustomized;
    private float pendingExperience;
    // Legacy stacks are retained in NBT until safely returned to the world on a server tick.
    private final java.util.List<ItemStack> overflow = new java.util.ArrayList<>();
    private final class FurnaceItemHandler extends ItemStacksResourceHandler {
        FurnaceItemHandler() {
            super(SLOT_COUNT);
        }

        NonNullList<ItemStack> inventory() {
            return stacks;
        }

        @Override
        public boolean isValid(int slot, ItemResource resource) {
            return canPlaceItem(slot, resource.toStack());
        }

        @Override
        protected int getCapacity(int slot, ItemResource resource) {
            return Math.min(getSlotLimit(slot), super.getCapacity(slot, resource));
        }

        @Override
        protected void onContentsChanged(int slot, ItemStack previous) {
            if (slot == 3) normalizeVisualColor();
            setChanged();
            if (slot == 3 || slot == 4) refreshVisualState();
        }
    }

    public ResourceHandler<ItemResource> itemHandler() {
        return itemHandler;
    }

    // Existing core progression values are retained as cooking-speed multipliers.
    private static final int[] SPEED = {1, 2, 3, 5, 7, 9, 11};

    private boolean checkedIdleLight;

    public TechFurnaceEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TECH_FURNACE.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, TechFurnaceEntity furnace) {
        if (!(level instanceof ServerLevel server)) return;

        if (!furnace.checkedIdleLight) {
            furnace.checkedIdleLight = true;
            // Older chunks may still contain block light from colored idle furnaces.
            if (!state.getValue(TechFurnaceBlock.LIT) && state.getValue(TechFurnaceBlock.VISUAL_COLOR) > 0) {
                level.getChunkSource().getLightEngine().checkBlock(pos);
            }
        }

        furnace.normalizeSpecialStacks();
        furnace.returnOverflow();
        long oldFuel = furnace.fuelUnits;
        int oldCook = furnace.cook;
        boolean oldLit = state.getValue(TechFurnaceBlock.LIT);
        boolean oldCore = state.getValue(TechFurnaceBlock.CORE);
        int mode = furnace.mode();
        boolean cooking = false;
        boolean lit;
        if (furnace.isGenerating()) {
            lit = furnace.generator.tick(server);
        } else {
            furnace.flushMineralBonus();
            cooking = furnace.cook(server, recipeType(mode));
            lit = furnace.fuelUnits >= furnace.fuelCost();
        }

        boolean core = furnace.coreTier() > 0;
        BlockState visual = state.setValue(TechFurnaceBlock.LIT, lit)
                .setValue(TechFurnaceBlock.CORE, core)
                .setValue(TechFurnaceBlock.COOKING, cooking)
                .setValue(TechFurnaceBlock.MODE, mode)
                .setValue(TechFurnaceBlock.VISUAL_COLOR, furnace.effectiveVisualColor());
        if (!visual.equals(state)) level.setBlock(pos, visual, 3);
        if (oldLit != lit || oldCore != core || oldFuel != furnace.fuelUnits || oldCook != furnace.cook
                || level.getGameTime() % 20 == 0) furnace.setChanged();
    }

    private boolean cook(ServerLevel level, RecipeType<? extends AbstractCookingRecipe> type) {
        var recipe = mineralBonus.isEmpty() ? findRecipe(type) : null;
        ItemStack result = recipe == null ? ItemStack.EMPTY : assemble(recipe);
        int speed = SPEED[coreTier()];
        if (result.isEmpty() || !canOutput(result)) {
            // Preserve the previous burn behavior for blocked recipes.
            fuelUnits = Math.max(0, fuelUnits - speed * FUEL_SCALE);
            cook = 0;
            return false;
        }

        var upgrade = upgrade();
        int cost = fuelCost();
        cookTotal = Math.max(1, recipe.cookingTime());
        int budget = FuelWork.step(speed, cook, cookTotal);
        int progressed = 0;
        while (budget > 0) {
            if (fuelUnits < cost && !startBurning(type)) break;
            int used = (int) Math.min(budget, fuelUnits / cost);
            fuelUnits -= (long) used * cost;
            cook += used;
            progressed += used;
            budget -= used;
        }

        if (cook >= cookTotal) {
            // The roll and the consumption occur together. Any output that does
            // not fit is saved as a concrete stack, never as another roll.
            boolean duplicate = upgrade != null && upgrade.category() == Category.MINERAL
                    && mineralBonusEligible(items.getFirst(), result)
                    && level.getRandom().nextInt(100) < upgrade.percent();
            smelt(result);
            if (duplicate) {
                mineralBonus = result.copy();
                flushMineralBonus();
            }
            cook = 0;
            pendingExperience += recipe.experience();
        } else if (progressed == 0 && cook > 0) {
            cook = Math.max(0, cook - 2);
        }

        if (fuelUnits < cost && hasRecipeWork(type)) startBurning(type);
        return progressed > 0;
    }

    public static boolean mineralBonusEligible(ItemStack input, ItemStack result) {
        return input.is(Tags.Items.RAW_MATERIALS) && result.is(Tags.Items.INGOTS);
    }

    private void flushMineralBonus() {
        if (mineralBonus.isEmpty()) return;
        ItemStack output = items.get(2);
        if (output.isEmpty()) {
            items.set(2, mineralBonus);
            mineralBonus = ItemStack.EMPTY;
            setChanged();
        } else if (ItemStack.isSameItemSameComponents(output, mineralBonus)) {
            int transfer = Math.min(mineralBonus.getCount(), output.getMaxStackSize() - output.getCount());
            if (transfer > 0) {
                output.grow(transfer);
                mineralBonus.shrink(transfer);
                setChanged();
            }
        }
    }

    private boolean hasRecipeWork(RecipeType<? extends AbstractCookingRecipe> type) {
        if (!mineralBonus.isEmpty() || items.get(0).isEmpty()) return false;
        AbstractCookingRecipe nextRecipe = findRecipe(type);
        return nextRecipe != null && canOutput(assemble(nextRecipe));
    }

    private boolean startBurning(RecipeType<? extends AbstractCookingRecipe> type) {
        int duration = consumeFuel(type);
        if (duration == 0) return false;
        fuelUnits += (long) duration * FUEL_SCALE;
        burnTotal = getBurnTime();
        return true;
    }

    private int fuelCost() {
        var upgrade = upgrade();
        return FUEL_SCALE - (upgrade != null && upgrade.category() == Category.FUEL ? upgrade.percent() : 0);
    }

    int consumeFuel(RecipeType<? extends AbstractCookingRecipe> type) {
        ItemStack fuel = items.get(1);
        int duration = fuel.getBurnTime(type, level.fuelValues());
        if (duration <= 0) return 0;

        ItemStack remainder = fuel.getCraftingRemainder();
        fuel.shrink(1);
        if (!remainder.isEmpty()) {
            if (fuel.isEmpty()) items.set(1, remainder);
            else overflow.add(remainder); // A stacked modded fuel can also return a container.
        }
        setChanged();
        return duration;
    }

    TechUpgradeItem upgrade() { return TechUpgradeItem.of(items.get(UPGRADE_SLOT)); }
    public boolean isGenerating() {
        var upgrade = upgrade();
        return upgrade != null && upgrade.category() == Category.GENERATOR;
    }
    public EnergyHandler energyHandler() { return generator; }
    public static boolean isRechargeable(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var energy = ItemAccess.forStack(stack).getCapability(Capabilities.Energy.ITEM);
        return energy != null && energy.getCapacityAsLong() > 0;
    }

    private AbstractCookingRecipe findRecipe(RecipeType<? extends AbstractCookingRecipe> type) {
        return level instanceof ServerLevel server && !items.getFirst().isEmpty()
                ? server.recipeAccess().getRecipeFor(type, new SingleRecipeInput(items.getFirst()), server)
                        .map(RecipeHolder::value).orElse(null)
                : null;
    }

    private ItemStack assemble(AbstractCookingRecipe recipe) {
        return recipe.assemble(new SingleRecipeInput(items.getFirst()), level.registryAccess());
    }

    private boolean canOutput(ItemStack result) {
        ItemStack output = items.get(2);
        return output.isEmpty() || ItemStack.isSameItemSameComponents(output, result)
                && output.getCount() + result.getCount() <= output.getMaxStackSize();
    }

    private void smelt(ItemStack result) {
        if (!canOutput(result)) return;
        if (items.get(2).isEmpty()) items.set(2, result.copy());
        else items.get(2).grow(result.getCount());
        items.get(0).shrink(1);
        setChanged();
    }

    /** Awards the recipe experience accumulated since the previous output collection. */
    public void awardPendingExperience(Player player) {
        if (pendingExperience <= 0) return;
        int points = (int) pendingExperience;
        float fraction = pendingExperience - points;
        if (fraction > 0 && player.getRandom().nextFloat() < fraction) points++;
        if (points > 0) player.giveExperiencePoints(points);
        pendingExperience = 0;
        setChanged();
    }

    private int mode() {
        return mode(items.get(4));
    }

    private static int mode(ItemStack module) {
        return module.is(ModItems.MODULE_BLAST_FURNACE.get()) ? 1
                : module.is(ModItems.MODULE_SMOKER.get()) ? 2 : 0;
    }

    public static RecipeType<? extends AbstractCookingRecipe> recipeType(ItemStack module) {
        return recipeType(mode(module));
    }

    private static RecipeType<? extends AbstractCookingRecipe> recipeType(int mode) {
        return mode == 1 ? RecipeType.BLASTING : mode == 2 ? RecipeType.SMOKING : RecipeType.SMELTING;
    }

    public int coreTier() { return coreTier(items.get(3)); }

    private static int coreTier(ItemStack stack) {
        if (stack.is(ModItems.CORE_BASE.get())) return 1;
        if (stack.is(ModItems.CORE_IRON.get())) return 2;
        if (stack.is(ModItems.CORE_GOLD.get())) return 3;
        if (stack.is(ModItems.CORE_EMERALD.get())) return 4;
        if (stack.is(ModItems.CORE_DIAMOND.get())) return 5;
        if (stack.is(ModItems.CORE_NETHERITE.get())) return 6;
        return 0;
    }

    public int getVisualColorIndex() { return color; }
    private int effectiveVisualColor() { return color; }

    private void refreshVisualState() {
        if (level == null || level.isClientSide()) return;
        BlockState old = getBlockState();
        BlockState next = old.setValue(TechFurnaceBlock.MODE, mode())
                .setValue(TechFurnaceBlock.CORE, coreTier() > 0)
                .setValue(TechFurnaceBlock.VISUAL_COLOR, effectiveVisualColor());
        if (!next.equals(old)) {
            // Flag 3 synchronizes the state and notifies the light engine when the
            // selected appearance changes the block's light emission.
            level.setBlock(worldPosition, next, 3);
        }
    }

    public void setVisualColorIndex(int value) {
        int allowed = coreTier();
        if (value < 0 || value > allowed) return;
        color = value;
        colorCustomized = allowed > 0;
        setChanged();
        refreshVisualState();
    }

    public int getCookTime() { return cook; }
    public int getCookTotal() { return cookTotal; }
    public int getBurnTime() { return (int) Math.min(Integer.MAX_VALUE, (fuelUnits + FUEL_SCALE - 1) / FUEL_SCALE); }
    public int getBurnTotal() { return burnTotal; }

    public void dropContents() {
        if (level == null || level.isClientSide()) return;
        for (ItemStack stack : items) if (!stack.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, worldPosition, stack);
        if (!mineralBonus.isEmpty()) overflow.add(mineralBonus);
        mineralBonus = ItemStack.EMPTY;
        returnOverflow();
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        dropContents();
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        items.clear();
        for (CompoundTag entry : input.listOrEmpty("Items", CompoundTag.CODEC)) {
            int slot = entry.getIntOr("Slot", -1);
            if (slot >= 0 && slot < items.size()) items.set(slot, readStack(entry, input.lookup()));
        }
        overflow.clear();
        for (CompoundTag entry : input.listOrEmpty("SpecialOverflow", CompoundTag.CODEC)) {
            ItemStack stack = readStack(entry, input.lookup());
            if (!stack.isEmpty()) overflow.add(stack);
        }
        normalizeSpecialStacks();
        fuelUnits = Math.clamp(input.getLongOr("FuelUnits",
                (long) Math.max(0, input.getIntOr("Burn", 0)) * FUEL_SCALE), 0, (long) Integer.MAX_VALUE * FUEL_SCALE);
        mineralBonus = input.read("MineralBonus", ItemStack.CODEC).orElse(ItemStack.EMPTY);
        generator.load(input);
        burnTotal = Math.max(0, input.getIntOr("BurnTotal", 0));
        cook = Math.max(0, input.getIntOr("Cook", 0));
        cookTotal = Math.max(1, input.getIntOr("CookTotal", 200));
        color = input.getIntOr("Color", 0);
        colorCustomized = input.getBooleanOr("ColorCustomized", false);
        pendingExperience = Math.max(0, input.getFloatOr("PendingExperience", 0));
        normalizeVisualColor();
    }

    private static ItemStack readStack(CompoundTag entry, HolderLookup.Provider registries) {
        // Vanilla updates known block entity inventories. The 1.19.2 mod's own
        // Items and SpecialOverflow lists also need the vanilla item-stack fix.
        if (entry.contains("Count")) {
            var legacy = new Dynamic<>(NbtOps.INSTANCE, entry);
            var upgraded = DataFixers.getDataFixer().update(References.ITEM_STACK, legacy,
                    3120, SharedConstants.getCurrentVersion().dataVersion().version());
            return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE),
                    upgraded.getValue()).result().orElse(ItemStack.EMPTY);
        }
        return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), entry)
                .result().orElse(ItemStack.EMPTY);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, items);
        var savedOverflow = output.list("SpecialOverflow", ItemStack.CODEC);
        for (ItemStack stack : overflow) savedOverflow.add(stack);
        output.putInt("Burn", getBurnTime());
        output.putLong("FuelUnits", fuelUnits);
        if (!mineralBonus.isEmpty()) output.store("MineralBonus", ItemStack.CODEC, mineralBonus);
        generator.save(output);
        output.putInt("BurnTotal", burnTotal);
        output.putInt("Cook", cook);
        output.putInt("CookTotal", cookTotal);
        output.putInt("Color", color);
        output.putBoolean("ColorCustomized", colorCustomized);
        output.putFloat("PendingExperience", pendingExperience);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public Component getDisplayName() { return Component.translatable("block.fornalhastech.tech_furnace"); }
    @Override
    public void writeClientSideData(AbstractContainerMenu menu, RegistryFriendlyByteBuf buffer) {
        buffer.writeBlockPos(worldPosition);
    }

    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new TechFurnaceMenu(id, inventory, this, worldPosition);
    }
    @Override public int getContainerSize() { return SLOT_COUNT; }
    public int getInventorySignal() {
        int visibleSize = isGenerating() ? SLOT_COUNT : CHARGE_SLOT;
        float fullness = 0;
        for (int slot = 0; slot < visibleSize; slot++) {
            ItemStack stack = getItem(slot);
            if (!stack.isEmpty()) fullness += (float) stack.getCount() / getMaxStackSize(stack);
        }
        return Mth.lerpDiscrete(fullness / visibleSize, 0, 15);
    }
    @Override public boolean isEmpty() { for (ItemStack stack : items) if (!stack.isEmpty()) return false; return true; }
    @Override public ItemStack getItem(int index) { return items.get(index); }

    private void normalizeVisualColor() {
        int tier = coreTier();
        if (tier == 0 || color < 0 || color > tier) colorCustomized = false;
        if (!colorCustomized) color = tier;
    }

    @Override public ItemStack removeItem(int index, int count) {
        ItemStack removed = net.minecraft.world.ContainerHelper.removeItem(items, index, count);
        if (!removed.isEmpty()) {
            setChanged();
            if (index == 3 || index == 4) {
                if (index == 3) normalizeVisualColor();
                refreshVisualState();
            }
        }
        return removed;
    }

    @Override public ItemStack removeItemNoUpdate(int index) {
        ItemStack removed = net.minecraft.world.ContainerHelper.takeItem(items, index);
        if (index == 3 || index == 4) {
            if (index == 3) normalizeVisualColor();
            refreshVisualState();
        }
        return removed;
    }

    @Override public void setItem(int index, ItemStack stack) {
        items.set(index, stack);
        if (index >= 3) normalizeSpecialStacks();
        else stack.setCount(Math.min(stack.getCount(), getMaxStackSize()));
        setChanged();
        if (index == 3 || index == 4) {
            if (index == 3) normalizeVisualColor();
            refreshVisualState();
        }
    }

    public int getSlotLimit(int slot) { return slot >= 3 && slot < SLOT_COUNT ? 1 : getMaxStackSize(); }

    private void normalizeSpecialStacks() {
        for (int slot = 3; slot < SLOT_COUNT; slot++) {
            ItemStack stack = items.get(slot);
            if (stack.getCount() > 1) {
                ItemStack excess = stack.copy();
                excess.setCount(stack.getCount() - 1);
                overflow.add(excess);
                stack.setCount(1);
                setChanged();
            }
        }
    }

    private void returnOverflow() {
        if (level == null || level.isClientSide() || overflow.isEmpty()) return;
        java.util.Iterator<ItemStack> pending = overflow.iterator();
        while (pending.hasNext()) {
            ItemStack stack = pending.next();
            net.minecraft.world.entity.item.ItemEntity dropped = new net.minecraft.world.entity.item.ItemEntity(
                    level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0,
                    worldPosition.getZ() + 0.5, stack.copy());
            dropped.setDefaultPickUpDelay();
            // Remove from the saved recovery queue only after the world accepts the item.
            if (level.addFreshEntity(dropped)) { pending.remove(); setChanged(); }
        }
    }

    @Override public boolean canPlaceItem(int index, ItemStack stack) {
        return switch (index) {
            case 0 -> !isGenerating() && !isComponent(stack);
            case 1 -> level != null && stack.getBurnTime(acceptedFuelType(), level.fuelValues()) > 0;
            case 3 -> items.get(3).isEmpty() && isCore(stack);
            case 4 -> items.get(4).isEmpty() && isModule(stack);
            case UPGRADE_SLOT -> items.get(UPGRADE_SLOT).isEmpty() && TechUpgradeItem.of(stack) != null;
            case CHARGE_SLOT -> isGenerating() && isRechargeable(stack);
            default -> false;
        };
    }

    public RecipeType<? extends AbstractCookingRecipe> acceptedFuelType() {
        return isGenerating() ? RecipeType.SMELTING : recipeType(items.get(4));
    }

    private boolean isComponent(ItemStack stack) {
        return isCore(stack) || isModule(stack) || TechUpgradeItem.of(stack) != null;
    }
    private boolean isCore(ItemStack stack) {
        return stack.is(ModItems.CORE_BASE.get()) || stack.is(ModItems.CORE_IRON.get())
                || stack.is(ModItems.CORE_GOLD.get()) || stack.is(ModItems.CORE_EMERALD.get())
                || stack.is(ModItems.CORE_DIAMOND.get()) || stack.is(ModItems.CORE_NETHERITE.get());
    }
    private boolean isModule(ItemStack stack) {
        return stack.is(ModItems.MODULE_BLAST_FURNACE.get()) || stack.is(ModItems.MODULE_SMOKER.get());
    }

    public ItemStack removeModule() {
        ItemStack module = items.get(4);
        if (module.isEmpty()) return ItemStack.EMPTY;
        items.set(4, ItemStack.EMPTY);
        setChanged();
        refreshVisualState();
        return module;
    }

    public boolean installModule(ItemStack held) {
        if (!items.get(4).isEmpty() || !isModule(held)) return false;
        ItemStack installed = held.copy();
        installed.setCount(1);
        items.set(4, installed);
        held.shrink(1);
        setChanged();
        refreshVisualState();
        return true;
    }

    @Override public void clearContent() {
        items.clear();
        color = 0;
        colorCustomized = false;
        pendingExperience = 0;
        setChanged();
        refreshVisualState();
    }
    @Override public boolean stillValid(Player player) { return level != null && level.getBlockEntity(worldPosition) == this
                && worldPosition.distToCenterSqr(player.position()) <= 64.0D; }
}

