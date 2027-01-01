package br.com.petrick.fornalhastech.blockentity;

/** Recipe progress is counted in half ticks so fractional speeds need no rounding. */
public final class FuelWork {
    public static final int WORK_PER_TICK = 2;
    // The persisted core IDs put copper (7) after netherite (6).
    private static final int[] SPEED_MULTIPLIERS = {1, 2, 10, 15, 20, 25, 50, 5};

    private FuelWork() {}

    public static int speedMultiplier(int coreTier) {
        return SPEED_MULTIPLIERS[coreTier];
    }

    public static long halfTicks(int nativeTicks) {
        return (long) Math.max(0, nativeTicks) * WORK_PER_TICK;
    }

    public static int step(int budget, long progress, long total) {
        return (int) Math.min(budget, Math.max(0L, total - progress));
    }
}
