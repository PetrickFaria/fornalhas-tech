package br.com.petrick.fornalhastech.blockentity;

/** Recipe progress is counted in half ticks so fractional speeds need no rounding. */
public final class FuelWork {
    public static final int WORK_PER_TICK = 2;

    private FuelWork() {}

    public static long halfTicks(int nativeTicks) {
        return (long) Math.max(0, nativeTicks) * WORK_PER_TICK;
    }
    public static int step(int speed, long progress, long total) {
        return (int) Math.min(Math.max(1, speed), Math.max(0L, total - progress));
    }
    /** Prime the next fuel at a tick boundary only when valid recipe work remains. */
    public static boolean shouldPrimeNextTick(int remainingBurn, boolean recipeWorkRemains) {
        return remainingBurn <= 0 && recipeWorkRemains;
    }
}
