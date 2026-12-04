package com.brandon3055.draconicevolution.blocks.tileentity;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * XP maths for the Grinder's XP buttons. Plain Java (no game classes) so it can be unit tested.
 */
public final class GrinderXp {

    private GrinderXp() {}

    /** Most levels one "take n levels" request may move. The count comes from the client. */
    public static final int MAX_TAKE_LEVELS = 1000;
    /** Levels above this are treated as this, so the XP maths stays inside int/long. */
    public static final int MAX_XP_LEVEL = 200_000_000;

    /**
     * Gives up to {@code levels} levels (at most {@link #MAX_TAKE_LEVELS}) out of {@code stored} XP, one level at a time,
     * and stops as soon as the store is empty. {@code needed} is read before each level, after the previous one was given.
     *
     * @return the XP left in the store.
     */
    public static int takeLevels(int levels, int stored, IntSupplier needed, IntConsumer give) {
        levels = Math.min(levels, MAX_TAKE_LEVELS);
        for (int i = 0; i < levels && stored > 0; i++) {
            int xp = Math.min(Math.max(1, needed.getAsInt()), stored);
            stored -= xp;
            give.accept(xp);
        }
        return stored;
    }

    /** XP needed to go from level to level + 1 (vanilla formula). */
    public static int xpForNext(int level) {
        level = Math.min(level, MAX_XP_LEVEL);
        return level >= 30 ? 112 + (level - 30) * 9 : level >= 15 ? 37 + (level - 15) * 5 : 7 + level * 2;
    }

    /** Total XP points needed to reach level from 0 (vanilla closed form). */
    public static long totalXp(int level) {
        long l = Math.max(0, Math.min(level, MAX_XP_LEVEL));
        if (l <= 16) return l * l + 6 * l;
        if (l <= 31) return (5 * l * l - 81 * l + 720) / 2;
        return (9 * l * l - 325 * l + 4440) / 2;
    }

    /** Level reached with xp points from 0, and the fraction into the next level. */
    public static double levelOf(long xp) {
        int lo = 0, hi = MAX_XP_LEVEL;
        while (lo < hi) { // highest level whose total is <= xp
            int mid = (lo + hi + 1) >>> 1;
            if (totalXp(mid) <= xp) lo = mid;
            else hi = mid - 1;
        }
        return lo + (double) (xp - totalXp(lo)) / xpForNext(lo);
    }
}
