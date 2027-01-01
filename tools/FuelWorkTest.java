import br.com.petrick.fornalhastech.blockentity.FuelWork;

public class FuelWorkTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        int[] tiers = {0, 1, 7, 2, 3, 4, 5, 6};
        int[] multipliers = {1, 2, 5, 10, 15, 20, 25, 50};
        for (int index = 0; index < tiers.length; index++) {
            int multiplier = FuelWork.speedMultiplier(tiers[index]);
            check(multiplier == multipliers[index], "Core speed for tier " + tiers[index]);
            verifyYield(multiplier, 200, 100, 8, 0);
            verifyYield(multiplier, 100, 100, 16, 0);
            verifyYield(multiplier, 200, 50, 16, 0);
            verifyYield(multiplier, 137, 100, 11, 93);
            verifyYield(multiplier, 3, 100, 533, 1);
        }
        check(FuelWork.halfTicks(Integer.MAX_VALUE) == 4_294_967_294L, "Recipe duration overflowed");
        check(FuelWork.step(100, 4_294_967_293L, 4_294_967_294L) == 1, "Overflow at last step");
        check(FuelWork.step(0, 0, 100) == 0, "An exhausted tick budget cannot advance a recipe");
        System.out.println("PASS: 8 core speeds, exact single-coal yield, fuel-efficiency discount, short recipes, work carry and overflow.");
    }

    private static void verifyYield(int multiplier, int time, int cost, int expectedItems, int expectedProgress) {
        int speed = multiplier * FuelWork.WORK_PER_TICK;
        long total = FuelWork.halfTicks(time);
        long fuel = FuelWork.halfTicks(1600) * 100;
        long progress = 0;
        long charged = 0;
        long items = 0;
        for (int tick = 1; fuel >= cost; tick++) {
            int budget = speed;
            while (budget > 0 && fuel >= cost) {
                int used = (int) Math.min(FuelWork.step(budget, progress, total), fuel / cost);
                progress += used;
                budget -= used;
                charged += (long) used * cost;
                fuel -= (long) used * cost;
                if (progress == total) {
                    items++;
                    progress = 0;
                }
            }
            long work = Math.min((long) tick * speed, FuelWork.halfTicks(1600) * 100 / cost);
            check(items * total + progress == work, "Work lost at a recipe or tick boundary");
            check(charged == work * cost, "Fuel charge differs from actual work");
        }
        check(items == expectedItems && progress == FuelWork.halfTicks(expectedProgress), "Unexpected fuel yield");
    }
}
