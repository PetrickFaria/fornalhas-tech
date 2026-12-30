package br.com.petrick.fornalhastech.config;

import br.com.petrick.fornalhastech.item.TechUpgradeItem.Tier;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.EnumMap;

public final class GeneratorConfig {
    public static final int ENERGY_PER_FUEL_TICK = 10;
    public static final int TICKS_TO_FULL = 1_000;
    public static final int TRANSFER_PER_TICK = 100;
    private static final int[] DEFAULT_CAPACITY = {12_500, 25_000, 50_000, 75_000, 100_000, 150_000};
    private static final EnumMap<Tier, ModConfigSpec.IntValue> CAPACITY = new EnumMap<>(Tier.class);
    public static final ModConfigSpec SPEC;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.comment("Storage capacity by generator tier, expressed in ER (1 ER = 1 FE).").push("generatorCapacity");
        for (Tier tier : Tier.values()) {
            CAPACITY.put(tier, builder.defineInRange(tier.id(), DEFAULT_CAPACITY[tier.ordinal()], 1, Integer.MAX_VALUE));
        }
        builder.pop();
        SPEC = builder.build();
    }

    private GeneratorConfig() {}

    public static int capacity(Tier tier) {
        return SPEC.isLoaded() ? CAPACITY.get(tier).get() : DEFAULT_CAPACITY[tier.ordinal()];
    }
}
