package br.com.petrick.fornalhastech.blockentity;

import br.com.petrick.fornalhastech.block.TechFurnaceBlock;
import br.com.petrick.fornalhastech.menu.TechFurnaceMenu;
import br.com.petrick.fornalhastech.registry.ModBlockEntities;
import br.com.petrick.fornalhastech.registry.ModItems;
import com.mojang.serialization.Dynamic;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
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
    private int burn;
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
            super(6);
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
        if (level.isClientSide()) return;

        if (!furnace.checkedIdleLight) {
            furnace.checkedIdleLight = true;
            // Older chunks may still contain block light from colored idle furnaces.
            if (!state.getValue(TechFurnaceBlock.LIT) && state.getValue(TechFurnaceBlock.VISUAL_COLOR) > 0) {
                level.getChunkSource().getLightEngine().checkBlock(pos);
            }
        }

        furnace.normalizeSpecialStacks();
        furnace.returnOverflow();
        int oldBurn = furnace.burn;
        int oldCook = furnace.cook;
        boolean oldLit = state.getValue(TechFurnaceBlock.LIT);
        boolean oldCore = state.getValue(TechFurnaceBlock.CORE);
        int mode = furnace.mode();
        var recipeType = recipeType(mode);
        AbstractCookingRecipe recipe = furnace.findRecipe(recipeType);
        ItemStack result = recipe == null ? ItemStack.EMPTY : furnace.assemble(recipe);
        boolean canCook = !result.isEmpty() && furnace.canOutput(result);

        int speed = SPEED[furnace.coreTier()];
        boolean cooking = false;
        if (canCook) {
            furnace.cookTotal = Math.max(1, recipe.cookingTime());
            // Use the same native recipe-work units for fuel and cooking. The last
            // step is capped to remaining recipe work, avoiding integer-rounding loss.
            int budget = FuelWork.step(speed, furnace.cook, furnace.cookTotal);
            int progressed = 0;
            while (budget > 0) {
                if (furnace.burn <= 0) furnace.startBurning(recipeType);
                if (furnace.burn <= 0) break;
                int used = Math.min(budget, furnace.burn);
                furnace.burn -= used;
                furnace.cook += used;
                progressed += used;
                budget -= used;
            }
            cooking = progressed > 0;
            if (furnace.cook >= furnace.cookTotal) {
                furnace.smelt(result);
                furnace.cook = 0;
                furnace.pendingExperience += recipe.experience();
            } else if (!cooking && furnace.cook > 0) {
                furnace.cook = Math.max(0, furnace.cook - 2);
            }
        } else {
            // Like vanilla, already burning fuel also expires while output/input is blocked.
            furnace.burn = Math.max(0, furnace.burn - speed);
            furnace.cook = 0;
        }
        // Decide LIT only after recipe completion and fuel transitions. If work can
        // continue and the prior unit ended exactly on this tick boundary, begin the
        // next unit now; its burn clock is first charged on the next server tick.
        if (furnace.burn <= 0
                && FuelWork.shouldPrimeNextTick(furnace.burn, furnace.hasRecipeWork(recipeType))) {
            furnace.startBurning(recipeType);
        }
        boolean lit = furnace.burn > 0;

        boolean core = furnace.coreTier() > 0;
        BlockState visual = state.setValue(TechFurnaceBlock.LIT, lit)
                .setValue(TechFurnaceBlock.CORE, core)
                .setValue(TechFurnaceBlock.COOKING, cooking)
                .setValue(TechFurnaceBlock.MODE, mode)
                .setValue(TechFurnaceBlock.VISUAL_COLOR, furnace.effectiveVisualColor());
        if (!visual.equals(state)) level.setBlock(pos, visual, 3);
        if (oldLit != lit || oldCore != core || oldBurn != furnace.burn || oldCook != furnace.cook || level.getLevelData().getGameTime() % 20 == 0) furnace.setChanged();
    }

    private boolean hasRecipeWork(RecipeType<? extends AbstractCookingRecipe> type) {
        if (items.get(0).isEmpty()) return false;
        AbstractCookingRecipe nextRecipe = findRecipe(type);
        return nextRecipe != null && canOutput(assemble(nextRecipe));
    }

    private void startBurning(RecipeType<? extends AbstractCookingRecipe> type) {
        ItemStack fuel = items.get(1);
        int duration = fuel.getBurnTime(type, level.fuelValues());
        if (duration <= 0) return;

        burn = duration;
        burnTotal = duration;
        ItemStack remainder = fuel.getCraftingRemainder();
        if (!remainder.isEmpty()) {
            items.set(1, remainder);
        } else {
            fuel.shrink(1);
        }
        setChanged();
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
    public int getBurnTime() { return burn; }
    public int getBurnTotal() { return burnTotal; }
    public boolean isBurning() { return burn > 0; }

    public void dropContents() {
        if (level == null || level.isClientSide()) return;
        for (ItemStack stack : items) if (!stack.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, worldPosition, stack);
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
        burn = Math.max(0, input.getIntOr("Burn", 0));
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
        output.putInt("Burn", burn);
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
    @Override public int getContainerSize() { return 6; }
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

    public int getSlotLimit(int slot) { return slot >= 3 && slot < 6 ? 1 : getMaxStackSize(); }

    private void normalizeSpecialStacks() {
        for (int slot = 3; slot < 6; slot++) {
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
            case 0 -> !isComponent(stack);
            case 1 -> level != null && stack.getBurnTime(recipeType(items.get(4)), level.fuelValues()) > 0;
            case 3 -> items.get(3).isEmpty() && isCore(stack);
            case 4 -> items.get(4).isEmpty() && isModule(stack);
            default -> false;
        };
    }

    private boolean isComponent(ItemStack stack) { return isCore(stack) || isModule(stack); }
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

