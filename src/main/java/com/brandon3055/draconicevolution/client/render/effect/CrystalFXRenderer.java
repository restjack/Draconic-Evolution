package com.brandon3055.draconicevolution.client.render.effect;

import com.brandon3055.brandonscore.client.shader.ShaderDraw;
import com.brandon3055.draconicevolution.client.shader.DEEffectShader;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

import java.util.*;

/** Persistent crystal effects are independent of ParticleEngine's groups and particle limit.
 * Live tile/camera reads happen during extraction; submission only sees immutable vertices. */
public final class CrystalFXRenderer {
    private CrystalFXRenderer() {}
    public static final Identifier HIGHLIGHT = id("textures/particle/energy_beam_highlight.png");
    private static final DEEffectShader SHADER = new DEEffectShader("crystal_fx", "crystal_fx",
            DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, true, false, false, false, true, false)
            .blend(BlendFunction.LIGHTNING);
    private static final ContextKey<List<Draw>> DRAWS = new ContextKey<>(id("crystal_effects"));
    private static final Set<CrystalFXBase<?>> ACTIVE = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Map<Identifier, RenderType> TYPES = new HashMap<>();
    private static final Matrix4f IDENTITY = new Matrix4f();

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("draconicevolution", path); }

    public static void init(IEventBus modBus) {
        modBus.addListener((RegisterRenderPipelinesEvent event) -> event.registerPipeline(SHADER.pipeline(VertexFormat.Mode.QUADS)));
        NeoForge.EVENT_BUS.addListener(CrystalFXRenderer::tick);
        NeoForge.EVENT_BUS.addListener(CrystalFXRenderer::extract);
        NeoForge.EVENT_BUS.addListener(CrystalFXRenderer::submit);
    }

    public static void add(CrystalFXBase<?> effect) { ACTIVE.add(effect); }

    private static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            var effect = iterator.next();
            if (mc.level == null || !effect.isAlive() || !effect.belongsTo(mc.level)) {
                effect.remove();
                iterator.remove();
            } else if (!mc.isPaused()) {
                effect.tick();
            }
        }
    }

    private static void extract(ExtractLevelRenderStateEvent event) {
        // One recorder per texture per frame: every effect with the same texture shares one render type, so the
        // custom-geometry storage merges them into one buffer, one parameter upload and one draw call.
        Map<Identifier, RecordingConsumer> batches = new LinkedHashMap<>();
        float partialTick = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        // DA #518: effects outside the view are not built (rings, beams and their ends behind the camera or off screen).
        var frustum = event.getFrustum();
        for (var effect : ACTIVE) {
            if (!effect.isAlive() || !effect.belongsTo(event.getLevel())) continue;
            if (frustum != null && !frustum.isVisible(effect.cullBox())) continue;
            var vertices = batches.computeIfAbsent(effect.texture(), texture -> new RecordingConsumer());
            vertices.begin();
            effect.render(vertices, event.getCamera(), partialTick);
            vertices.end();
        }
        List<Draw> draws = new ArrayList<>(batches.size());
        // SHADER is private to this class and its parameters never change after construction, so one capture per
        // texture per frame carries exactly the parameters each effect used to capture on its own.
        SHADER.getModelMatUniform().glUniformMatrix4f(IDENTITY);
        for (var batch : batches.entrySet()) {
            int[] frozen = batch.getValue().finish();
            if (frozen.length == 0) continue;
            RenderType type = TYPES.computeIfAbsent(batch.getKey(), texture -> SHADER.renderType(
                    "draconicevolution/crystal_effect", texture, VertexFormat.Mode.QUADS));
            // A new capture every frame (not one kept for good): a fresh render type is appended to the custom
            // geometry map at this submit, as before, so crystal effects keep their place among other translucent draws.
            draws.add(new Draw(ShaderDraw.capture(type), frozen));
        }
        event.getRenderState().setRenderData(DRAWS, List.copyOf(draws));
    }

    private static void submit(SubmitCustomGeometryEvent event) {
        List<Draw> draws = event.getLevelRenderState().getRenderData(DRAWS);
        if (draws == null) return;
        for (var draw : draws) {
            int[] d = draw.vertices();
            event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(), draw.type(), (pose, buffer) -> {
                for (int i = 0; i < d.length; i += STRIDE) {
                    buffer.addVertex(pose, f(d[i]), f(d[i + 1]), f(d[i + 2])).setColor(d[i + 3])
                            .setUv(f(d[i + 4]), f(d[i + 5])).setUv2(d[i + 6], d[i + 7]);
                }
            });
        }
    }

    private static float f(int bits) { return Float.intBitsToFloat(bits); }

    /** {@code vertices}: {@link #STRIDE} ints per vertex (x, y, z, color, u, v, lightU, lightV; floats as raw bits). */
    private record Draw(RenderType type, int[] vertices) {}
    static final int STRIDE = 8;

    /**
     * Records exactly the POSITION_COLOR_TEX_LIGHTMAP fields used by all five crystal effects, packed into one int
     * array per texture. Each effect starts from the same defaults as before, and an effect that ends on an unfinished
     * quad loses those vertices, as its own QUADS draw never showed them, so quads never straddle two effects.
     */
    static final class RecordingConsumer implements VertexConsumer {
        private int[] data = new int[STRIDE * 64];
        private int size, effectStart;
        private boolean pending;
        private float x, y, z, u, v;
        private int color, lightU, lightV;
        void begin() {
            effectStart = size;
            pending = false;
            x = y = z = u = v = 0;
            color = -1; lightU = 240; lightV = 240;
        }
        void end() {
            flush();
            pending = false;
            int stray = ((size - effectStart) / STRIDE) % 4;
            size -= stray * STRIDE;
        }
        private void flush() {
            if (!pending) return;
            if (size + STRIDE > data.length) data = Arrays.copyOf(data, data.length * 2);
            data[size] = Float.floatToRawIntBits(x);
            data[size + 1] = Float.floatToRawIntBits(y);
            data[size + 2] = Float.floatToRawIntBits(z);
            data[size + 3] = color;
            data[size + 4] = Float.floatToRawIntBits(u);
            data[size + 5] = Float.floatToRawIntBits(v);
            data[size + 6] = lightU;
            data[size + 7] = lightV;
            size += STRIDE;
        }
        int[] finish() { return Arrays.copyOf(data, size); }
        @Override public VertexConsumer addVertex(float x, float y, float z) {
            flush(); this.x = x; this.y = y; this.z = z; pending = true; return this;
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) {
            return setColor((a << 24) | (r << 16) | (g << 8) | b);
        }
        @Override public VertexConsumer setColor(int color) { this.color = color; return this; }
        @Override public VertexConsumer setUv(float u, float v) { this.u = u; this.v = v; return this; }
        @Override public VertexConsumer setUv2(int u, int v) { lightU = u; lightV = v; return this; }
        @Override public VertexConsumer setUv1(int u, int v) { throw new UnsupportedOperationException("Crystal format has no overlay"); }
        @Override public VertexConsumer setNormal(float x, float y, float z) { throw new UnsupportedOperationException("Crystal format has no normals"); }
        @Override public VertexConsumer setLineWidth(float width) { throw new UnsupportedOperationException("Crystal format has no lines"); }
    }
}
