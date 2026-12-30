package br.com.petrick.fornalhastech.blockentity;

import br.com.petrick.fornalhastech.config.GeneratorConfig;
import br.com.petrick.fornalhastech.item.TechUpgradeItem.Category;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.energy.EnergyHandlerUtil;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

final class FurnaceGenerator extends SnapshotJournal<FurnaceGenerator.State> implements EnergyHandler {
    private static final int RATE_SCALE = 5_000; // Keep the fraction stored by older saves.
    private static final Direction[] SIDES = Direction.values();
    private final TechFurnaceEntity furnace;
    private int stored;
    private long potential;
    private int generationRemainder;
    private long transferTick = Long.MIN_VALUE;
    private int transferred;

    FurnaceGenerator(TechFurnaceEntity furnace) {
        this.furnace = furnace;
    }

    @Override
    public long getAmountAsLong() {
        return stored;
    }

    @Override
    public long getCapacityAsLong() {
        var upgrade = furnace.upgrade();
        return upgrade != null && upgrade.category() == Category.GENERATOR ? upgrade.capacity() : 0;
    }

    boolean tick(ServerLevel level) {
        boolean generating = generate();

        // Charge the internal item first, then share the remaining budget with
        // adjacent receivers. External requests use this same per-tick budget.
        if (stored > 0 && !furnace.getItem(TechFurnaceEntity.CHARGE_SLOT).isEmpty()) {
            var item = ItemAccess.forHandlerIndexStrict(furnace.itemHandler(), TechFurnaceEntity.CHARGE_SLOT);
            EnergyHandlerUtil.move(this, item.getCapability(Capabilities.Energy.ITEM), GeneratorConfig.TRANSFER_PER_TICK, null);
        }
        long time = level.getGameTime();
        int first = (int) Math.floorMod(time, SIDES.length);
        for (int i = 0; i < SIDES.length && stored > 0 && availableToTransfer(time) > 0; i++) {
            Direction side = SIDES[(first + i) % SIDES.length];
            var target = level.getCapability(Capabilities.Energy.BLOCK,
                    furnace.getBlockPos().relative(side), side.getOpposite());
            EnergyHandlerUtil.move(this, target, GeneratorConfig.TRANSFER_PER_TICK, null);
        }
        return generating;
    }

    private boolean generate() {
        int capacity = getCapacityAsInt();
        int free = capacity - stored;
        if (free <= 0 || (potential == 0 && !startFuel())) return false;

        // The remainder keeps fractional ER in units of 1/RATE_SCALE.
        long progress = (long) capacity * (RATE_SCALE / GeneratorConfig.TICKS_TO_FULL) + generationRemainder;
        int budget = Math.min(free, (int) (progress / RATE_SCALE));
        int remaining = budget;
        while (remaining > 0) {
            if (potential == 0 && !startFuel()) break;
            int converted = (int) Math.min(potential, remaining);
            potential -= converted;
            remaining -= converted;
        }

        // A fuel boundary can use another item in the same tick. If the
        // slot is empty, only completed work counts toward the rate.
        int nextRemainder = remaining == 0 ? (int) (progress % RATE_SCALE) : generationRemainder;
        int generated = budget - remaining;
        if (generated > 0 || nextRemainder != generationRemainder) {
            stored += generated;
            generationRemainder = nextRemainder;
            furnace.setChanged();
        }
        return true;
    }

    private boolean startFuel() {
        int duration = furnace.consumeFuel(RecipeType.SMELTING);
        potential = (long) duration * GeneratorConfig.ENERGY_PER_FUEL_TICK;
        return potential > 0;
    }

    @Override
    public int insert(int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonNegative(amount);
        return 0;
    }

    @Override
    public int extract(int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonNegative(amount);
        if (getCapacityAsLong() == 0 || !(furnace.getLevel() instanceof ServerLevel level)) return 0;
        long time = level.getGameTime();
        int extracted = Math.min(amount, Math.min(stored, availableToTransfer(time)));
        if (extracted == 0) return 0;
        updateSnapshots(transaction);
        if (transferTick != time) {
            transferTick = time;
            transferred = 0;
        }
        stored -= extracted;
        transferred += extracted;
        return extracted;
    }

    private int availableToTransfer(long time) {
        return GeneratorConfig.TRANSFER_PER_TICK - (transferTick == time ? transferred : 0);
    }

    void load(ValueInput input) {
        stored = Math.max(0, input.getIntOr("Energy", 0));
        potential = Math.max(0, input.getLongOr("FuelEnergyPotential", 0));
        generationRemainder = Math.clamp(input.getIntOr("GenerationRemainder", 0), 0, RATE_SCALE - 1);
    }

    void save(ValueOutput output) {
        output.putInt("Energy", stored);
        output.putLong("FuelEnergyPotential", potential);
        output.putInt("GenerationRemainder", generationRemainder);
    }

    record State(int stored, long transferTick, int transferred) {}

    @Override protected State createSnapshot() { return new State(stored, transferTick, transferred); }

    @Override
    protected void revertToSnapshot(State state) {
        stored = state.stored();
        transferTick = state.transferTick();
        transferred = state.transferred();
    }

    @Override protected void onRootCommit(State original) { furnace.setChanged(); }
}
