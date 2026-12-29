package br.com.petrick.fornalhastech.block;

/** Light cast into the world by an actively burning furnace. */
public final class FurnaceLightLevel {
    private FurnaceLightLevel() {}
    public static int get(int visualColor, boolean burning) {
        if (!burning) return 0;
        return visualColor > 0 ? 15 : 10;
    }
}

