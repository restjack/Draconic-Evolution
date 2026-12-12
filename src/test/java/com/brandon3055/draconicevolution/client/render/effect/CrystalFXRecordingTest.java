package com.brandon3055.draconicevolution.client.render.effect;

import org.junit.jupiter.api.Test;

import static com.brandon3055.draconicevolution.client.render.effect.CrystalFXRenderer.STRIDE;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Many crystal effects recorded into one shared batch give the same vertices each would have drawn on its own. */
public class CrystalFXRecordingTest {

    private static void quad(CrystalFXRenderer.RecordingConsumer r, float base) {
        for (int i = 0; i < 4; i++) {
            r.addVertex(base + i, -0.0F, Float.MIN_VALUE).setColor(0x80FF2010 + i).setUv(base, 1 - base).setUv2(15, 200 + i);
        }
    }

    @Test
    void effectsShareOneBatchBitExact() {
        var r = new CrystalFXRenderer.RecordingConsumer();
        r.begin();
        quad(r, 0.1F);
        r.end();
        r.begin();
        quad(r, 7.25F);
        quad(r, -3.5F);
        r.end();
        int[] d = r.finish();
        assertEquals(12 * STRIDE, d.length);
        assertEquals(Float.floatToRawIntBits(7.25F + 2), d[6 * STRIDE]);
        assertEquals(Float.floatToRawIntBits(-0.0F), d[6 * STRIDE + 1]);
        assertEquals(Float.floatToRawIntBits(Float.MIN_VALUE), d[6 * STRIDE + 2]);
        assertEquals(0x80FF2010 + 2, d[6 * STRIDE + 3]);
        assertEquals(Float.floatToRawIntBits(1 - 7.25F), d[6 * STRIDE + 5]);
        assertEquals(15, d[6 * STRIDE + 6]);
        assertEquals(202, d[6 * STRIDE + 7]);
    }

    @Test
    void eachEffectStartsFromTheDefaults() {
        var r = new CrystalFXRenderer.RecordingConsumer();
        r.begin();
        r.addVertex(1, 2, 3).setColor(0x11223344).setUv(0.5F, 0.5F).setUv2(1, 2);
        for (int i = 0; i < 3; i++) r.addVertex(i, i, i);
        r.end();
        r.begin();
        for (int i = 0; i < 4; i++) r.addVertex(i, i, i);
        r.end();
        int[] d = r.finish();
        // Inside one effect the last colour, uv and light carry on to later vertices, as before.
        assertEquals(0x11223344, d[3 * STRIDE + 3]);
        // A new effect does not inherit them: white, uv 0, full light.
        assertEquals(-1, d[4 * STRIDE + 3]);
        assertEquals(Float.floatToRawIntBits(0F), d[4 * STRIDE + 4]);
        assertEquals(240, d[4 * STRIDE + 6]);
        assertEquals(240, d[4 * STRIDE + 7]);
    }

    @Test
    void unfinishedQuadNeverJoinsTheNextEffect() {
        var r = new CrystalFXRenderer.RecordingConsumer();
        r.begin();
        quad(r, 0);
        r.addVertex(9, 9, 9);
        r.addVertex(9, 9, 9);
        r.end();
        r.begin();
        r.end();
        r.begin();
        quad(r, 1);
        r.end();
        int[] d = r.finish();
        assertEquals(8 * STRIDE, d.length);
        assertEquals(Float.floatToRawIntBits(1F), d[4 * STRIDE]);
    }

    @Test
    void growsPastTheFirstBlock() {
        var r = new CrystalFXRenderer.RecordingConsumer();
        r.begin();
        for (int q = 0; q < 100; q++) quad(r, q);
        r.end();
        int[] d = r.finish();
        assertEquals(400 * STRIDE, d.length);
        assertEquals(Float.floatToRawIntBits(99F + 3), d[399 * STRIDE]);
    }
}
