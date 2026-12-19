package com.brandon3055.draconicevolution.client.render.tile;

import com.brandon3055.brandonscore.client.shader.ShaderDraw;
import com.brandon3055.draconicevolution.DEConfig;
import com.brandon3055.draconicevolution.DraconicEvolution;
import com.brandon3055.draconicevolution.client.DEShaders;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4fc;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * DA #518: the energy crystal shader crystals of one frame in shared draws. Before, every crystal in view made two
 * render types and a GPU parameter buffer of its own each frame (Brandon's Core's {@code capture} and
 * {@code withPose}), so 200 crystals were 200 draws. Now the first crystal of a frame opens a draw (one render type,
 * the shader clock taken once) and the next ones, up to {@link #SLOTS}, join it: their matrices, tier colour, distance
 * fade and I/O flow go in the draw's entries ({@code ShaderDraw.capture(type, entries)}, Brandon's Core port.7), their
 * cached vertices carry the entry's index in Color. The shader is the same program ({@code DE_BATCHED}), so the look
 * is the same. Crystals in a draw are written farthest first. Render thread only.
 */
public final class CrystalBatch {
    private CrystalBatch() {}

    /** Crystals in one draw: 176 + 64 * 160 = 10416 bytes, under the 16384 every OpenGL 3.3 card allows for a block. */
    public static final int SLOTS = 64;
    /** One entry (std140): mat4 CrystalMat, mat4 LocalMat, vec4 ColourMip, vec4 Flow. */
    static final int STRIDE = 160;
    static final int CRYSTAL_MAT = 0, LOCAL_MAT = 64, COLOUR_MIP = 128, FLOW = 144;

    /** The collector copies the pose it is given; the batched shader reads each crystal's own matrix. */
    private static final PoseStack IDENTITY = new PoseStack();
    private static final float[] MAT = new float[16];
    private static long frame;
    private static Draw open;
    private static Boolean available;
    private static RenderType batchedType;

    /** Counts frames, so a draw never takes crystals from the next one. Client only. */
    public static void register() {
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre e) -> frame++);
    }

    /**
     * Whether crystals go to the shared draw: the client config {@code batchedCrystalDraws} is on and the loaded Brandon's
     * Core has {@code ShaderDraw.capture(type, extra)} (port.7 or newer). Otherwise every crystal is drawn on its own.
     */
    public static boolean enabled() {
        if (!DEConfig.batchedCrystalDraws) return false;
        if (available == null) {
            try {
                ShaderDraw.class.getMethod("capture", RenderType.class, ByteBuffer.class);
                available = true;
            } catch (NoSuchMethodException e) {
                available = false;
                DraconicEvolution.LOGGER.warn("Brandon's Core has no batched shader draw (needs port.7 or newer); energy crystals are drawn one by one");
            }
        }
        return available;
    }

    private static RenderType batchedType() {
        if (batchedType == null) batchedType = DEShaders.ENERGY_CRYSTAL_BATCHED.renderType("de_energy_crystal_batched", null, VertexFormat.Mode.QUADS);
        return batchedType;
    }

    /**
     * Adds one crystal. {@code crystalMat} = the pose times the crystal's own matrix, {@code localMat} = its own matrix
     * (block space), {@code xyzuv} = its cached vertices in its own space (x, y, z, u, v each).
     */
    static void add(Matrix4fc crystalMat, Matrix4fc localMat, SubmitNodeCollector collector, float[] xyzuv,
                    float r, float g, float b, float mipmap, float flowDir, float nx, float ny, float nz) {
        Draw d = open;
        if (d == null || d.used >= SLOTS || d.drawn || d.frame != frame || d.owner != collector) {
            open = d = new Draw(frame, collector);
            collector.submitCustomGeometry(IDENTITY, d.type, d::write);
        }
        int slot = d.used++;
        int at = slot * STRIDE;
        ByteBuffer e = d.entries;
        crystalMat.get(MAT);
        for (int i = 0; i < 16; i++) e.putFloat(at + CRYSTAL_MAT + i * 4, MAT[i]);
        localMat.get(MAT);
        for (int i = 0; i < 16; i++) e.putFloat(at + LOCAL_MAT + i * 4, MAT[i]);
        e.putFloat(at + COLOUR_MIP, r).putFloat(at + COLOUR_MIP + 4, g).putFloat(at + COLOUR_MIP + 8, b).putFloat(at + COLOUR_MIP + 12, mipmap);
        e.putFloat(at + FLOW, flowDir).putFloat(at + FLOW + 4, nx).putFloat(at + FLOW + 8, ny).putFloat(at + FLOW + 12, nz);
        d.geo[slot] = xyzuv;
        d.dist[slot] = crystalMat.m30() * crystalMat.m30() + crystalMat.m31() * crystalMat.m31() + crystalMat.m32() * crystalMat.m32();
    }

    private static final class Draw {
        final ByteBuffer entries = ByteBuffer.allocate(SLOTS * STRIDE).order(ByteOrder.nativeOrder());
        /** One render type per draw: Brandon's Core uploads its block (the clock) and these entries with it. */
        final RenderType type = ShaderDraw.capture(batchedType(), entries);
        final float[][] geo = new float[SLOTS][];
        final float[] dist = new float[SLOTS];
        final int[] order = new int[SLOTS];
        final long frame;
        final Object owner;
        int used;
        boolean drawn;

        Draw(long frame, Object owner) {
            this.frame = frame;
            this.owner = owner;
        }

        void write(PoseStack.Pose pose, VertexConsumer vc) {
            drawn = true;
            backToFront(dist, used, order);
            for (int i = 0; i < used; i++) {
                int slot = order[i];
                float[] v = geo[slot];
                int lo = slot & 255, hi = slot >> 8;
                for (int o = 0; o + 4 < v.length; o += 5) {
                    vc.addVertex(v[o], v[o + 1], v[o + 2]).setUv(v[o + 3], v[o + 4]).setColor(lo, hi, 0, 255);
                }
            }
        }
    }

    /** Slot order farthest first ({@code dist} = squared distance per slot); ties keep slot order. */
    static int[] backToFront(float[] dist, int count, int[] out) {
        for (int i = 0; i < count; i++) out[i] = i;
        for (int i = 1; i < count; i++) {
            int s = out[i];
            float d = dist[s];
            int j = i - 1;
            while (j >= 0 && dist[out[j]] < d) {
                out[j + 1] = out[j];
                j--;
            }
            out[j + 1] = s;
        }
        return out;
    }
}
