package com.brandon3055.draconicevolution.client.sound;

import com.brandon3055.draconicevolution.DEConfig;
import com.brandon3055.draconicevolution.blocks.tileentity.TileGenerator;
import com.brandon3055.draconicevolution.client.handler.ClientEventHandler;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.util.HashMap;
import java.util.Map;

/**
 * DA #518: client-side sharing for many working generators (client config {@code generatorSharedSound} and
 * {@code generatorFewerParticles}).
 * <ul>
 * <li>Sound: generators in the same 8 x 8 x 8 block cell share one looping sound. The first working generator of a
 * cell leads it and plays its own sound as before (its mode sets the pitch); the others stay quiet while it works.
 * 200 generators side by side play a few sounds instead of 200 (also quieter overall).</li>
 * <li>Particles: only for a generator in front of the camera (in its view cone, with a margin) or within 2 blocks,
 * half as often from 8 to 16 blocks, and at most {@link #PARTICLE_BUDGET} spawn rolls a client tick for all
 * generators together. One generator close by looks as before.</li>
 * </ul>
 * Client thread only.
 */
public final class GeneratorGroups {
    private GeneratorGroups() {}

    /** Generator particle spawn rolls a client tick, all generators together. */
    static final int PARTICLE_BUDGET = 16;
    private static final int CELL_SHIFT = 3;

    private static final Map<Long, TileGenerator> LEADERS = new HashMap<>();
    private static final Map<Long, Integer> SEEN = new HashMap<>();
    private static int budgetTick = Integer.MIN_VALUE;
    private static int budget;

    /** The cell key of a block position (8 blocks a side). */
    static long cell(BlockPos pos) {
        return BlockPos.asLong(pos.getX() >> CELL_SHIFT, pos.getY() >> CELL_SHIFT, pos.getZ() >> CELL_SHIFT);
    }

    /**
     * Whether this working generator plays its sound this tick. Always true with {@code generatorSharedSound} off.
     * Call once a client tick from a working generator's sound handler.
     */
    public static boolean leadsSound(TileGenerator tile) {
        if (!DEConfig.generatorSharedSound) return true;
        int now = ClientEventHandler.elapsedTicks;
        long key = cell(tile.getBlockPos());
        TileGenerator leader = LEADERS.get(key);
        if (leader == tile) {
            SEEN.put(key, now);
            return true;
        }
        Integer seen = SEEN.get(key);
        boolean stale = leader == null || leader.isRemoved() || leader.getLevel() != tile.getLevel() || !leader.active.get()
                || seen == null || now - seen > 1 || now < seen;
        if (!stale) return false;
        if (LEADERS.size() > 4096) {
            LEADERS.clear();
            SEEN.clear();
        }
        LEADERS.put(key, tile);
        SEEN.put(key, now);
        return true;
    }

    /**
     * Whether a working generator rolls for particles this tick. Always true with {@code generatorFewerParticles} off
     * (the old 16 block range still applies outside).
     */
    public static boolean rollParticles(TileGenerator tile, RandomSource rand) {
        if (!DEConfig.generatorFewerParticles) return true;
        Minecraft mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 eye = camera.position();
        BlockPos pos = tile.getBlockPos();
        double dx = pos.getX() + 0.5 - eye.x, dy = pos.getY() + 0.5 - eye.y, dz = pos.getZ() + 0.5 - eye.z;
        double distSq = dx * dx + dy * dy + dz * dz;
        if (distSq > 4) {
            Vector3fc look = camera.forwardVector();
            double dist = Math.sqrt(distSq);
            double cos = (dx * look.x() + dy * look.y() + dz * look.z()) / dist;
            if (cos < viewCos(mc)) return false;
            if (distSq > 8 * 8 && rand.nextBoolean()) return false;
        }
        int now = ClientEventHandler.elapsedTicks;
        if (budgetTick != now) {
            budgetTick = now;
            budget = PARTICLE_BUDGET;
        }
        if (budget <= 0) return false;
        budget--;
        return true;
    }

    /** Cosine of the half angle of the view cone: the screen's corner direction plus 15 degrees, never below 0 (90 degrees). */
    private static double viewCos(Minecraft mc) {
        double fov = Math.toRadians(mc.options.fov().get());
        var window = mc.getWindow();
        double aspect = window.getHeight() > 0 ? (double) window.getWidth() / window.getHeight() : 16D / 9D;
        double halfDiag = Math.atan(Math.tan(fov / 2) * Math.sqrt(1 + aspect * aspect));
        return Math.max(0, Math.cos(Math.min(Math.PI / 2, halfDiag + Math.toRadians(15))));
    }
}
