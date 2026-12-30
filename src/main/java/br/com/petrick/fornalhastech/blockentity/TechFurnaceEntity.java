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
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import static br.com.petrick.fornalhastech.blockentity.FurnaceSlots.*;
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
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class TechFurnaceEntity extends BlockEntity implements WorldlyContainer, MenuProvider {
    private final FurnaceItemHandler itemHandler = new FurnaceItemHandler();
    private final NonNullList<ItemStack> items = itemHandler.inventory();
    public static final int UPGRADE_SLOT = UPGRADE;
    public static final int CHARGE_SLOT = CHARGE;
    public static final int SLOT_COUNT = COUNT;
    private static final int FUEL_PER_WORK = 100;
    private static final int FUEL_SCALE = FUEL_PER_WORK * FuelWork.WORK_PER_TICK;
    // Color IDs are persisted. Copper is appended without renumbering the old palette.
    public static final int COPPER_COLOR = 7;
    private final FurnaceGenerator generator = new FurnaceGenerator(this);
    private long fuelUnits;
    private ItemStack mineralBonus = ItemStack.EMPTY;
    private int burnTotal;
    private int activeFuelLane;
    private long cook;
    private long cookTotal = FuelWork.halfTicks(200);
    private int inputLane;
    private Identifier cookingRecipe;
    private int color;
    private boolean colorCustomized;
    private float pendingExperience;
    // Legacy stacks are retained in NBT until safely returned to the world on a server tick.
    private final java.util.List<ItemStack> fuelOverflow = new java.util.ArrayList<>();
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
        public int extract(int slot, ItemResource resource, int amount, TransactionContext transaction) {
            if (slot == UPGRADE_SLOT && !FurnaceSlots.fitsUpgrade(TechFurnaceEntity.this, ItemStack.EMPTY)) return 0;
            return super.extract(slot, resource, amount, transaction);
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

    private final AutomationBank automatedInput = new AutomationBank(INPUT);
    private final AutomationBank automatedFuel = new AutomationBank(FUEL);
    private final AutomationBank automatedOutput = new AutomationBank(OUTPUT);

    public ResourceHandler<ItemResource> itemHandler(Direction side) {
        return side == null ? itemHandler : automationBank(side);
    }

    private AutomationBank automationBank(Direction side) {
        return switch (side) {
            case UP -> automatedInput;
            case DOWN -> automatedOutput;
            default -> automatedFuel;
        };
    }

    private final class AutomationBank implements ResourceHandler<ItemResource> {
        private final int group;

        AutomationBank(int group) {
            this.group = group;
        }

        @Override public int size() { return group == OUTPUT ? MAX_BANK_SIZE * 2 : MAX_BANK_SIZE; }

        private int slot(int lane) {
            return lane < MAX_BANK_SIZE ? FurnaceSlots.index(group, lane) : FurnaceSlots.index(FUEL, lane - MAX_BANK_SIZE);
        }

        private boolean visible(int lane) {
            int slot = slot(lane);
            if (FurnaceSlots.lane(slot) >= storageSlots(FurnaceSlots.group(slot))) return false;
            if (lane < MAX_BANK_SIZE) return group == FUEL || !isGenerating();
            var stack = items.get(slot);
            return stack.is(Items.BUCKET) || stack.is(Items.WATER_BUCKET);
        }

        @Override public ItemResource getResource(int lane) {
            return visible(lane) ? itemHandler.getResource(slot(lane)) : ItemResource.EMPTY;
        }

        @Override public long getAmountAsLong(int lane) {
            return visible(lane) ? itemHandler.getAmountAsLong(slot(lane)) : 0;
        }

        @Override public long getCapacityAsLong(int lane, ItemResource resource) {
            return visible(lane) ? itemHandler.getCapacityAsLong(slot(lane), resource) : 0;
        }

        @Override public boolean isValid(int lane, ItemResource resource) {
            return group != OUTPUT && visible(lane) && itemHandler.isValid(slot(lane), resource);
        }

        @Override public int insert(int lane, ItemResource resource, int amount, TransactionContext transaction) {
            return isValid(lane, resource) ? itemHandler.insert(slot(lane), resource, amount, transaction) : 0;
        }

        @Override public int extract(int lane, ItemResource resource, int amount, TransactionContext transaction) {
            return group == OUTPUT && visible(lane) ? itemHandler.extract(slot(lane), resource, amount, transaction) : 0;
        }
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        AutomationBank bank = automationBank(side);
        return java.util.stream.IntStream.range(0, bank.size()).filter(bank::visible).map(bank::slot).toArray();
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return (side == null || FurnaceSlots.group(slot) == automationBank(side).group) && canPlaceItem(slot, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        if (side != Direction.DOWN || FurnaceSlots.lane(slot) >= storageSlots(FurnaceSlots.group(slot))) return false;
        return switch (FurnaceSlots.group(slot)) {
            case OUTPUT -> !isGenerating();
            case FUEL -> stack.is(Items.BUCKET) || stack.is(Items.WATER_BUCKET);
            default -> false;
        };
    }

    // Existing core progression values are retained as cooking-speed multipliers.
    private static final int[] SPEED = {2, 4, 6, 10, 14, 18, 22, 5};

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
        furnace.restoreFuelOverflow();
        long oldFuel = furnace.fuelUnits;
        long oldCook = furnace.cook;
        boolean oldLit = state.getValue(TechFurnaceBlock.LIT);
        boolean oldCore = state.getValue(TechFurnaceBlock.CORE);
        int mode = furnace.mode();
        boolean cooking = false;
        boolean generating = false;
        boolean lit;
        if (furnace.isGenerating()) {
            generating = furnace.generator.tick(server);
            lit = generating;
        } else {
            furnace.flushMineralBonus();
            cooking = furnace.cook(server, recipeType(mode));
            lit = furnace.fuelUnits >= furnace.fuelCost();
        }

        boolean core = furnace.coreTier() > 0;
        BlockState visual = state.setValue(TechFurnaceBlock.LIT, lit)
                .setValue(TechFurnaceBlock.CORE, core)
                .setValue(TechFurnaceBlock.COOKING, cooking)
                .setValue(TechFurnaceBlock.GENERATING, generating)
                .setValue(TechFurnaceBlock.MODE, mode)
                .setValue(TechFurnaceBlock.VISUAL_COLOR, furnace.effectiveVisualColor());
        if (!visual.equals(state)) level.setBlock(pos, visual, 3);
        if (oldLit != lit || oldCore != core || oldFuel != furnace.fuelUnits || oldCook != furnace.cook
                || level.getGameTime() % 20 == 0) furnace.setChanged();
    }

    private boolean cook(ServerLevel level, RecipeType<? extends AbstractCookingRecipe> type) {
        CookingJob job = findJob(level, type);
        int speed = SPEED[coreTier()];
        if (job == null) {
            // Keep the existing burn behavior when there is no usable recipe or output space.
            fuelUnits = Math.max(0, fuelUnits - speed * FUEL_PER_WORK);
            cook = 0;
            cookingRecipe = null;
            return false;
        }

        Identifier recipeId = job.recipe().id().identifier();
        if (inputLane != job.lane() || (cookingRecipe != null && !cookingRecipe.equals(recipeId))) cook = 0;
        inputLane = job.lane();
        cookingRecipe = recipeId;
        AbstractCookingRecipe recipe = job.recipe().value();
        var upgrade = upgrade();
        int cost = fuelCost();
        cookTotal = FuelWork.halfTicks(Math.max(1, recipe.cookingTime()));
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
            ItemStack input = items.get(FurnaceSlots.index(INPUT, inputLane));
            // Save an unplaced bonus as a stack so it never rolls twice.
            boolean duplicate = upgrade != null && upgrade.category() == Category.MINERAL
                    && mineralBonusEligible(input, job.result()) && level.getRandom().nextInt(100) < upgrade.percent();
            insertOutput(job.result());
            input.shrink(1);
            if (duplicate) {
                mineralBonus = job.result().copy();
                flushMineralBonus();
            }
            cook = 0;
            cookingRecipe = null;
            inputLane = (inputLane + 1) % storageSlots(INPUT);
            pendingExperience += recipe.experience();
            setChanged();
        } else if (progressed == 0 && cook > 0) {
            cook = Math.max(0, cook - FuelWork.halfTicks(2));
        }

        if (fuelUnits < cost && findJob(level, type) != null) startBurning(type);
        return progressed > 0;
    }

    public static boolean mineralBonusEligible(ItemStack input, ItemStack result) {
        return input.is(Tags.Items.RAW_MATERIALS) && result.is(Tags.Items.INGOTS);
    }

    private void flushMineralBonus() {
        if (mineralBonus.isEmpty()) return;
        int inserted = insertOutput(mineralBonus);
        if (inserted > 0) {
            mineralBonus.shrink(inserted);
            setChanged();
        }
    }

    private CookingJob findJob(ServerLevel server, RecipeType<? extends AbstractCookingRecipe> type) {
        if (!mineralBonus.isEmpty()) return null;
        int lanes = storageSlots(INPUT);
        for (int offset = 0; offset < lanes; offset++) {
            int lane = (inputLane + offset) % lanes;
            ItemStack input = items.get(FurnaceSlots.index(INPUT, lane));
            if (input.isEmpty()) continue;
            SingleRecipeInput single = new SingleRecipeInput(input);
            var recipe = server.recipeAccess().getRecipeFor(type, single, server).orElse(null);
            if (recipe == null) continue;
            ItemStack result = recipe.value().assemble(single, server.registryAccess());
            if (!result.isEmpty() && canOutput(result)) return new CookingJob(lane, recipe, result);
        }
        return null;
    }

    private record CookingJob(int lane, RecipeHolder<? extends AbstractCookingRecipe> recipe, ItemStack result) {}

    private int outputRoom(ItemStack output, ItemStack result) {
        if (output.isEmpty()) return getMaxStackSize(result);
        if (!ItemStack.isSameItemSameComponents(output, result)) return 0;
        return Math.max(0, getMaxStackSize(output) - output.getCount());
    }

    private boolean canOutput(ItemStack result) {
        int remaining = result.getCount();
        for (int lane = 0; lane < storageSlots(OUTPUT); lane++) {
            remaining -= outputRoom(items.get(FurnaceSlots.index(OUTPUT, lane)), result);
            if (remaining <= 0) return true;
        }
        return false;
    }

    private int insertOutput(ItemStack result) {
        int remaining = result.getCount();
        for (int pass = 0; pass < 2 && remaining > 0; pass++) {
            for (int lane = 0; lane < storageSlots(OUTPUT) && remaining > 0; lane++) {
                int slot = FurnaceSlots.index(OUTPUT, lane);
                ItemStack output = items.get(slot);
                if (output.isEmpty() != (pass == 1)) continue;
                int count = Math.min(remaining, outputRoom(output, result));
                if (count == 0) continue;
                if (output.isEmpty()) items.set(slot, result.copyWithCount(count));
                else output.grow(count);
                remaining -= count;
            }
        }
        return result.getCount() - remaining;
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
        return FUEL_PER_WORK - (upgrade != null && upgrade.category() == Category.FUEL ? upgrade.percent() : 0);
    }

    int consumeFuel(RecipeType<? extends AbstractCookingRecipe> type) {
        for (int lane = 0; lane < storageSlots(FUEL); lane++) {
            int slot = FurnaceSlots.index(FUEL, lane);
            ItemStack fuel = items.get(slot);
            int duration = fuel.getBurnTime(type, level.fuelValues());
            if (duration <= 0) continue;

            activeFuelLane = lane;
            ItemStack remainder = fuel.getCraftingRemainder();
            fuel.shrink(1);
            if (!remainder.isEmpty()) {
                if (fuel.isEmpty()) items.set(slot, remainder);
                else overflow.add(remainder);
            }
            setChanged();
            return duration;
        }
        return 0;
    }

    public int storageSlots(int group) { return FurnaceSlots.bankSize(items.get(UPGRADE_SLOT), group); }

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

    public static int coreTier(ItemStack stack) {
        if (stack.is(ModItems.CORE_BASE.get())) return 1;
        if (stack.is(ModItems.CORE_COPPER.get())) return COPPER_COLOR;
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
        int tier = coreTier();
        if (!canUseColor(tier, value)) return;
        color = value;
        colorCustomized = tier > 0;
        setChanged();
        refreshVisualState();
    }

    public static boolean canUseColor(int tier, int color) {
        if (color < 0 || color > COPPER_COLOR) return false;
        if (color == COPPER_COLOR) return tier >= 2;
        return color <= (tier == COPPER_COLOR ? 1 : tier);
    }

    public int getCookTime() { return (int) (cook / FuelWork.WORK_PER_TICK); }
    public int getCookTotal() { return (int) (cookTotal / FuelWork.WORK_PER_TICK); }
    public int getBurnTime() { return (int) Math.min(Integer.MAX_VALUE, (fuelUnits + FUEL_SCALE - 1) / FUEL_SCALE); }
    public int getBurnTotal() { return burnTotal; }
    public int getActiveFuelLane() { return Math.min(activeFuelLane, storageSlots(FUEL) - 1); }

    public void dropContents() {
        if (level == null || level.isClientSide()) return;
        for (ItemStack stack : items) if (!stack.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, worldPosition, stack);
        overflow.addAll(fuelOverflow);
        fuelOverflow.clear();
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
        fuelOverflow.clear();
        for (ItemStack stack : input.listOrEmpty("FuelOverflow", ItemStack.CODEC)) {
            if (!stack.isEmpty()) fuelOverflow.add(stack);
        }
        for (int lane = storageSlots(FUEL); lane < MAX_BANK_SIZE; lane++) {
            ItemStack stack = ContainerHelper.takeItem(items, FurnaceSlots.index(FUEL, lane));
            if (!stack.isEmpty()) fuelOverflow.add(stack);
        }
        normalizeSpecialStacks();
        long savedFuel = Math.clamp(input.getLongOr("FuelUnits",
                (long) Math.max(0, input.getIntOr("Burn", 0)) * FUEL_PER_WORK), 0, (long) Integer.MAX_VALUE * FUEL_PER_WORK);
        fuelUnits = savedFuel * FuelWork.WORK_PER_TICK + (input.getBooleanOr("FuelHalfUnit", false) ? 1 : 0);
        mineralBonus = input.read("MineralBonus", ItemStack.CODEC).orElse(ItemStack.EMPTY);
        generator.load(input);
        burnTotal = Math.max(0, input.getIntOr("BurnTotal", 0));
        activeFuelLane = Math.clamp(input.getIntOr("ActiveFuelLane", 0), 0, MAX_BANK_SIZE - 1);
        cook = FuelWork.halfTicks(input.getIntOr("Cook", 0)) + (input.getBooleanOr("CookHalfTick", false) ? 1 : 0);
        cookTotal = FuelWork.halfTicks(Math.max(1, input.getIntOr("CookTotal", 200)));
        inputLane = Math.clamp(input.getIntOr("CookLane", 0), 0, MAX_BANK_SIZE - 1);
        cookingRecipe = input.getString("CookingRecipe").map(Identifier::tryParse).orElse(null);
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
        // Keep the original NBT units and save the extra half independently.
        output.putLong("FuelUnits", fuelUnits / FuelWork.WORK_PER_TICK);
        if (fuelUnits % FuelWork.WORK_PER_TICK != 0) output.putBoolean("FuelHalfUnit", true);
        if (!fuelOverflow.isEmpty()) {
            var savedFuelOverflow = output.list("FuelOverflow", ItemStack.CODEC);
            for (ItemStack stack : fuelOverflow) savedFuelOverflow.add(stack);
        }
        if (!mineralBonus.isEmpty()) output.store("MineralBonus", ItemStack.CODEC, mineralBonus);
        generator.save(output);
        output.putInt("BurnTotal", burnTotal);
        if (activeFuelLane != 0) output.putInt("ActiveFuelLane", activeFuelLane);
        output.putInt("Cook", getCookTime());
        if (cook % FuelWork.WORK_PER_TICK != 0) output.putBoolean("CookHalfTick", true);
        output.putInt("CookTotal", getCookTotal());
        output.putInt("CookLane", inputLane);
        if (cookingRecipe != null) output.putString("CookingRecipe", cookingRecipe.toString());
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
        int visibleSize = 0;
        float fullness = 0;
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            int group = FurnaceSlots.group(slot);
            if (slot == CHARGE_SLOT && !isGenerating()) continue;
            if (group >= 0 && FurnaceSlots.lane(slot) >= storageSlots(group)) continue;
            visibleSize++;
            ItemStack stack = getItem(slot);
            if (!stack.isEmpty()) fullness += (float) stack.getCount() / getMaxStackSize(stack);
        }
        return Mth.lerpDiscrete(fullness / visibleSize, 0, 15);
    }
    @Override public boolean isEmpty() { for (ItemStack stack : items) if (!stack.isEmpty()) return false; return true; }
    @Override public ItemStack getItem(int index) { return items.get(index); }

    private void normalizeVisualColor() {
        int tier = coreTier();
        if (tier == 0 || !canUseColor(tier, color)) colorCustomized = false;
        if (!colorCustomized) color = tier;
    }

    @Override public ItemStack removeItem(int index, int count) {
        if (index == UPGRADE_SLOT && !FurnaceSlots.fitsUpgrade(this, ItemStack.EMPTY)) return ItemStack.EMPTY;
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
        if (index == UPGRADE_SLOT && !FurnaceSlots.fitsUpgrade(this, ItemStack.EMPTY)) return ItemStack.EMPTY;
        ItemStack removed = net.minecraft.world.ContainerHelper.takeItem(items, index);
        if (index == 3 || index == 4) {
            if (index == 3) normalizeVisualColor();
            refreshVisualState();
        }
        return removed;
    }

    @Override public void setItem(int index, ItemStack stack) {
        if (index == UPGRADE_SLOT && (level == null || !level.isClientSide()) && !FurnaceSlots.fitsUpgrade(this, stack)) return;
        items.set(index, stack);
        if (index >= CORE && index < BASE_COUNT) normalizeSpecialStacks();
        else stack.setCount(Math.min(stack.getCount(), getMaxStackSize()));
        setChanged();
        if (index == 3 || index == 4) {
            if (index == 3) normalizeVisualColor();
            refreshVisualState();
        }
    }

    public int getSlotLimit(int slot) { return slot >= CORE && slot < BASE_COUNT ? 1 : getMaxStackSize(); }

    private void normalizeSpecialStacks() {
        for (int slot = CORE; slot < BASE_COUNT; slot++) {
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

    private void restoreFuelOverflow() {
        var pending = fuelOverflow.iterator();
        while (pending.hasNext()) {
            ItemStack stack = pending.next();
            for (int pass = 0; pass < 2 && !stack.isEmpty(); pass++) {
                for (int lane = 0; lane < storageSlots(FUEL) && !stack.isEmpty(); lane++) {
                    int slot = FurnaceSlots.index(FUEL, lane);
                    ItemStack current = items.get(slot);
                    if (current.isEmpty()) {
                        if (pass == 0) continue;
                    } else if (pass == 1 || !ItemStack.isSameItemSameComponents(current, stack)) continue;
                    int moved = Math.min(stack.getCount(), getMaxStackSize(stack) - current.getCount());
                    if (moved <= 0) continue;
                    if (current.isEmpty()) items.set(slot, stack.copyWithCount(moved));
                    else current.grow(moved);
                    stack.shrink(moved);
                    setChanged();
                }
            }
            if (stack.isEmpty()) pending.remove();
        }
    }

    @Override public boolean canPlaceItem(int index, ItemStack stack) {
        int group = FurnaceSlots.group(index);
        if (group >= 0) {
            if (FurnaceSlots.lane(index) >= storageSlots(group)) return false;
            return switch (group) {
                case INPUT -> !isGenerating() && !isComponent(stack);
                case FUEL -> level != null && stack.getBurnTime(acceptedFuelType(), level.fuelValues()) > 0;
                default -> false;
            };
        }
        return switch (index) {
            case CORE -> items.get(CORE).isEmpty() && isCore(stack);
            case MODULE -> items.get(MODULE).isEmpty() && isModule(stack);
            case UPGRADE_SLOT -> items.get(UPGRADE_SLOT).isEmpty() && TechUpgradeItem.of(stack) != null
                    && FurnaceSlots.fitsUpgrade(this, stack);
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
        return coreTier(stack) > 0;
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
        fuelOverflow.clear();
        color = 0;
        colorCustomized = false;
        pendingExperience = 0;
        setChanged();
        refreshVisualState();
    }
    @Override public boolean stillValid(Player player) { return level != null && level.getBlockEntity(worldPosition) == this
                && worldPosition.distToCenterSqr(player.position()) <= 64.0D; }
}

