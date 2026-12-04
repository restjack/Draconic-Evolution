package com.brandon3055.draconicevolution.blocks.tileentity;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Grinder XP buttons: the "take n levels" count comes from the client and must not hang the server.
 */
public class GrinderLevelsTest {

    /** Vanilla Player.getXpNeededForNextLevel, copied so the test does not depend on GrinderXp.xpForNext. */
    private static int vanillaNeeded(int level) {
        if (level >= 30) return 112 + (level - 30) * 9;
        return level >= 15 ? 37 + (level - 15) * 5 : 7 + level * 2;
    }

    @Test
    public void hugeRequestStopsWhenStoreIsEmpty() {
        AtomicInteger given = new AtomicInteger();
        AtomicInteger calls = new AtomicInteger();
        int left = GrinderXp.takeLevels(Integer.MAX_VALUE, 100, () -> 7, xp -> {
            given.addAndGet(xp);
            calls.incrementAndGet();
        });
        assertEquals(0, left);
        assertEquals(100, given.get());
        assertEquals(15, calls.get()); // 14 x 7 + 2
    }

    @Test
    public void requestIsClampedTo1000Levels() {
        AtomicInteger calls = new AtomicInteger();
        int left = GrinderXp.takeLevels(Integer.MAX_VALUE, Integer.MAX_VALUE, () -> 1, xp -> calls.incrementAndGet());
        assertEquals(GrinderXp.MAX_TAKE_LEVELS, calls.get());
        assertEquals(1000, GrinderXp.MAX_TAKE_LEVELS);
        assertEquals(Integer.MAX_VALUE - 1000, left);
    }

    @Test
    public void takeLevelsFollowsThePlayersLevel() {
        int[] level = {0};
        AtomicInteger given = new AtomicInteger();
        int left = GrinderXp.takeLevels(3, 1000, () -> vanillaNeeded(level[0]), xp -> {
            given.addAndGet(xp);
            level[0]++;
        });
        assertEquals(7 + 9 + 11, given.get());
        assertEquals(1000 - 27, left);
    }

    @Test
    public void totalXpMatchesVanilla() {
        // Known vanilla totals (Minecraft Wiki, "Experience").
        assertEquals(0, GrinderXp.totalXp(0));
        assertEquals(315, GrinderXp.totalXp(15));
        assertEquals(352, GrinderXp.totalXp(16));
        assertEquals(394, GrinderXp.totalXp(17));
        assertEquals(1395, GrinderXp.totalXp(30));
        assertEquals(1507, GrinderXp.totalXp(31));
        assertEquals(1628, GrinderXp.totalXp(32));
        assertEquals(5345, GrinderXp.totalXp(50));
        assertEquals(30970, GrinderXp.totalXp(100));

        long sum = 0;
        for (int level = 0; level <= 500; level++) {
            assertEquals(sum, GrinderXp.totalXp(level), "level " + level);
            assertEquals(vanillaNeeded(level), GrinderXp.xpForNext(level), "level " + level);
            assertEquals(level, GrinderXp.levelOf(sum), 1e-9, "level " + level);
            sum += vanillaNeeded(level);
        }
    }

    @Test
    public void hugeLevelsStayFast() {
        // /xp can set a level of Integer.MAX_VALUE; this used to loop once per level.
        long total = GrinderXp.totalXp(Integer.MAX_VALUE);
        assertEquals(GrinderXp.totalXp(GrinderXp.MAX_XP_LEVEL), total);
        assertEquals(GrinderXp.MAX_XP_LEVEL, (int) GrinderXp.levelOf(total));
        assertEquals(16.5, GrinderXp.levelOf(GrinderXp.totalXp(16) + 21), 1e-9); // 42 XP for level 16 -> 17
    }
}
