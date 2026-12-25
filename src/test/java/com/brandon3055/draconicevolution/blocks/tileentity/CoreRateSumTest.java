package com.brandon3055.draconicevolution.blocks.tileentity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Energy core rate history sums (#651): huge rates from unlimited cores must stop at the long limit, not wrap negative.
 */
public class CoreRateSumTest {

    @Test
    public void normalValuesAreUnchanged() {
        long[][] cases = {{0, 0}, {5, 7}, {-5, 7}, {1_000_000_000L, -3}, {Long.MAX_VALUE, 0}, {Long.MIN_VALUE, 0},
                {Long.MAX_VALUE, Long.MIN_VALUE}, {Long.MAX_VALUE - 1, 1}, {Long.MIN_VALUE + 1, -1}};
        for (long[] c : cases) {
            assertEquals(c[0] + c[1], TileEnergyCore.saturatedAdd(c[0], c[1]));
        }
        long[][] subs = {{0, 0}, {7, 5}, {5, 7}, {Long.MAX_VALUE, 0}, {0, Long.MAX_VALUE}, {-1, Long.MAX_VALUE}, {Long.MIN_VALUE, -1}};
        for (long[] c : subs) {
            assertEquals(c[0] - c[1], TileEnergyCore.saturatedSub(c[0], c[1]));
        }
    }

    @Test
    public void overflowStopsAtTheLimit() {
        assertEquals(Long.MAX_VALUE, TileEnergyCore.saturatedAdd(Long.MAX_VALUE, 1));
        assertEquals(Long.MAX_VALUE, TileEnergyCore.saturatedAdd(Long.MAX_VALUE, Long.MAX_VALUE));
        assertEquals(Long.MIN_VALUE, TileEnergyCore.saturatedAdd(Long.MIN_VALUE, -1));
        assertEquals(Long.MIN_VALUE, TileEnergyCore.saturatedAdd(Long.MIN_VALUE, Long.MIN_VALUE));
        assertEquals(Long.MAX_VALUE, TileEnergyCore.saturatedSub(Long.MAX_VALUE, -1));
        assertEquals(Long.MAX_VALUE, TileEnergyCore.saturatedSub(0, Long.MIN_VALUE));
        assertEquals(Long.MIN_VALUE, TileEnergyCore.saturatedSub(Long.MIN_VALUE, 1));
        assertEquals(Long.MIN_VALUE, TileEnergyCore.saturatedSub(-2, Long.MAX_VALUE));
    }

    @Test
    public void fillingUnlimitedCoreStaysPositive() {
        // A creative source reporting a near-limit input every tick for a full minute (1200 ticks).
        long sum = 0;
        for (int i = 0; i < TileEnergyCore.MINUTE_TICKS; i++) {
            sum = TileEnergyCore.saturatedAdd(sum, TileEnergyCore.saturatedSub(Long.MAX_VALUE - 10, 0));
        }
        assertEquals(Long.MAX_VALUE, sum);
        long perTick = sum / TileEnergyCore.MINUTE_TICKS;
        assertEquals(Long.MAX_VALUE / TileEnergyCore.MINUTE_TICKS, perTick);
    }
}
