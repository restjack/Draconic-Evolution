package com.brandon3055.draconicevolution.client.render;

import com.brandon3055.brandonscore.client.render.ExtractedModel;
import com.brandon3055.brandonscore.client.shader.ShaderDraw;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * DA #518: a model run through CodeChicken Lib once, in its own space, and placed each frame through the pose with the
 * CCL matrix the renderer used before ({@code Matrix4.toMatrix4f()}), instead of being run through CCL every frame.
 * <p>
 * Shader batches keep their vertices but take a fresh snapshot of the shader's parameters in {@link #frame()} (time,
 * colours, set just before, as the old per-frame code did), so they animate exactly as before. Their model matrix
 * comes from the pose ({@link ExtractedModel#submit}), so the cached local vertices land where the old block-space
 * ones did.
 */
public final class CachedModel {
    private final RenderType[] asked;
    private final boolean[] shaded;
    private final List<ExtractedModel.Batch> batches;
    private final ExtractedModel still;
    private final boolean anyShader;

    private CachedModel(List<RenderType> asked, ExtractedModel model) {
        this.asked = asked.toArray(new RenderType[0]);
        this.batches = model.batches();
        this.shaded = new boolean[batches.size()];
        boolean any = false;
        for (int i = 0; i < shaded.length; i++) any |= shaded[i] = ShaderDraw.hasParameters(batches.get(i).type());
        this.anyShader = any;
        this.still = model;
    }

    /** Runs {@code draw} once into a capture (draw it with an identity matrix) and keeps the result. */
    public static CachedModel capture(Consumer<MultiBufferSource> draw) {
        ExtractedModel.Capture capture = new ExtractedModel.Capture();
        List<RenderType> asked = new ArrayList<>();
        draw.accept(type -> {
            asked.add(type);
            return capture.getBuffer(type);
        });
        return new CachedModel(asked, capture.finish());
    }

    /**
     * This frame's model: the same vertex lists, shader batches with a new parameter snapshot. Call it where the
     * shader's parameters are set (extraction). Without a shader batch it is the cached model itself, no allocation.
     */
    public ExtractedModel frame() {
        if (!anyShader) return still;
        List<ExtractedModel.Batch> out = new ArrayList<>(batches.size());
        for (int i = 0; i < batches.size(); i++) {
            ExtractedModel.Batch b = batches.get(i);
            out.add(shaded[i] ? new ExtractedModel.Batch(ShaderDraw.capture(asked[i]), b.vertices()) : b);
        }
        return new ExtractedModel(out);
    }

    /**
     * Draws the plain (non-shader) batches through {@code mat} with every vertex's colour multiplied by {@code rgba}
     * (CCL's RRGGBBAA, as {@code baseColour} took it; capture with baseColour -1) and its light set to {@code light},
     * for a model whose only per-frame change is a tint and a light level.
     */
    public void submitTinted(PoseStack pose, SubmitNodeCollector collector, Matrix4f mat, int rgba, int light) {
        int tr = rgba >>> 24, tg = (rgba >>> 16) & 255, tb = (rgba >>> 8) & 255, ta = rgba & 255;
        pose.pushPose();
        pose.mulPose(mat);
        for (int i = 0; i < batches.size(); i++) {
            if (shaded[i]) continue;
            List<ExtractedModel.Vertex> verts = batches.get(i).vertices();
            collector.submitCustomGeometry(pose, batches.get(i).type(), (p, vc) -> {
                for (ExtractedModel.Vertex v : verts) {
                    int c = v.color();
                    int a = ((c >>> 24) * ta) / 255, r = (((c >>> 16) & 255) * tr) / 255, g = (((c >>> 8) & 255) * tg) / 255, b = ((c & 255) * tb) / 255;
                    vc.addVertex(p, v.x(), v.y(), v.z()).setColor(r, g, b, a).setUv(v.u(), v.v()).setOverlay(v.overlay()).setLight(light)
                            .setNormal(p, v.nx(), v.ny(), v.nz());
                }
            });
        }
        pose.popPose();
    }

    /** Submits {@code model} through {@code mat} (null = as it is). */
    public static void submit(PoseStack pose, SubmitNodeCollector collector, ExtractedModel model, Matrix4f mat) {
        if (mat == null) {
            model.submit(pose, collector);
            return;
        }
        pose.pushPose();
        pose.mulPose(mat);
        model.submit(pose, collector);
        pose.popPose();
    }

    /** A model of this frame and the matrix placing it, for a render state. */
    public record Placed(ExtractedModel model, Matrix4f mat) {
        public void submit(PoseStack pose, SubmitNodeCollector collector) {
            CachedModel.submit(pose, collector, model, mat);
        }
    }
}
