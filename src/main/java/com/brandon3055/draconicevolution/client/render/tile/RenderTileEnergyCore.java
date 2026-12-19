package com.brandon3055.draconicevolution.client.render.tile;

import codechicken.lib.colour.Colour;
import codechicken.lib.math.MathHelper;
import codechicken.lib.render.CCModel;
import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.buffer.TransformingVertexConsumer;
import codechicken.lib.render.model.OBJParser;
import codechicken.lib.vec.Matrix4;
import codechicken.lib.vec.Vector3;
import com.brandon3055.brandonscore.client.render.MultiBlockRenderers;
import com.brandon3055.brandonscore.client.shader.BCShaders;
import com.brandon3055.brandonscore.lib.datamanager.ManagedPos;
import com.brandon3055.brandonscore.multiblock.MultiBlockDefinition;
import com.brandon3055.draconicevolution.DraconicEvolution;
import com.brandon3055.draconicevolution.blocks.tileentity.TileEnergyCore;
import com.brandon3055.draconicevolution.client.DEShaders;
import com.brandon3055.draconicevolution.client.handler.ClientEventHandler;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import com.brandon3055.brandonscore.client.render.ExtractedModel;
import com.brandon3055.draconicevolution.client.render.CachedModel;
import com.brandon3055.draconicevolution.client.render.DEModelEmission;
import net.minecraft.client.renderer.rendertype.RenderTypes;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;

import java.util.Map;

/**
 * Created by brandon3055 on 2/4/2016.
 */
public class RenderTileEnergyCore implements BlockEntityRenderer<TileEnergyCore, RenderTileEnergyCore.State> {
    public static final double[] SCALES = {1.1, 1.7, 2.3, 3.6, 5.5, 7.1, 8.6, 10.2};

    private static final RenderType innerCoreType = RenderTypes.entitySolid(Identifier.fromNamespaceAndPath(DraconicEvolution.MODID, "textures/block/energy_core/energy_core_base.png"));

    private static final RenderType outerCoreType = TileRenderPipelines.CORE_OUTER;
    private static final RenderType innerStabType = TileRenderPipelines.CORE_STAB_INNER;
    private static final RenderType outerStabType = TileRenderPipelines.CORE_STAB_OUTER;
    private static final RenderType beamType = TileRenderPipelines.CORE_BEAM;
    private static final RenderType coreShaderType = DEShaders.energyCoreShader.renderType("de_energy_core",
            Identifier.fromNamespaceAndPath(DraconicEvolution.MODID, "textures/block/energy_core/energy_core_overlay.png"), VertexFormat.Mode.QUADS);

    private final CCModel modelStabilizerSphere;
    private final CCModel modelEnergyCore;

    //TODO switch core to VBOs, Requires custom shaders to apply transforms
//    private final VBORenderType coreType;
//    private final VBORenderType shieldType;

    public RenderTileEnergyCore(BlockEntityRendererProvider.Context context) {
        Map<String, CCModel> map = new OBJParser(Identifier.fromNamespaceAndPath(DraconicEvolution.MODID, "models/block/energy_core/stabilizer_sphere.obj")).quads().ignoreMtl().parse();
        modelStabilizerSphere = CCModel.combine(map.values());
        modelStabilizerSphere.computeNormals();

        map = new OBJParser(Identifier.fromNamespaceAndPath(DraconicEvolution.MODID, "models/block/energy_core/energy_core_model.obj")).quads().ignoreMtl().parse();
        modelEnergyCore = CCModel.combine(map.values());
        modelEnergyCore.computeNormals();

//        coreType = new VBORenderType(innerCoreType, (format, builder) -> {
//            CCRenderState ccrs = CCRenderState.instance();
//            ccrs.reset();
//            ccrs.bind(builder, format);
//            modelEnergyCore.render(ccrs);
//        });
//
//        shieldType = new VBORenderType(outerCoreType, (format, builder) -> {
//            CCRenderState ccrs = CCRenderState.instance();
//            ccrs.reset();
//            ccrs.bind(builder, format);
//            modelEnergyCore.render(ccrs);
//        });

    }


    public static class State extends BlockEntityRenderState {
        ExtractedModel geometry;
        /** DA #518: this frame's cached pieces in draw order (beams are still built each frame), and the tinted inner core. */
        final java.util.List<CachedModel.Placed> pieces = new java.util.ArrayList<>();
        CachedModel innerCore;
        org.joml.Matrix4f innerMat;
        int innerColour, innerLight;
        ExtractedBuildGuide guide;
        net.minecraft.client.renderer.block.BlockModelRenderState plainCore; // eli.8: effects off -> the plain core block
    }

    @Override
    public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(TileEnergyCore tile, State state, float partialTicks, Vec3 cameraPosition,
                                   ModelFeatureRenderer.CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(tile, state, partialTicks, cameraPosition, breakProgress);
        state.guide = tile.buildGuide.get() && tile.getMultiBlockDef() != null
                ? ExtractedBuildGuide.extract(tile.getLevel(), tile.getBlockPos(), tile.getMultiBlockDef(), partialTicks) : null;
        state.geometry = null;
        state.pieces.clear();
        state.innerCore = null;
        extractCached(tile, partialTicks, state);
        state.plainCore = null;
        if (!com.brandon3055.draconicevolution.DEConfig.blockEffectRendering && tile.active.get()) {
            // An active core block is invisible (RenderShape); with effects off draw its inactive model so the block stays visible.
            state.plainCore = com.brandon3055.draconicevolution.client.render.StructureModelCache.get(
                    tile.getBlockState().setValue(com.brandon3055.draconicevolution.blocks.machines.EnergyCore.ACTIVE, false));
        }
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.plainCore != null) state.plainCore.submitMultiLayer(poseStack, collector, state.lightCoords, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, 0);
        if (state.guide != null) state.guide.submit(poseStack, collector);
        if (state.geometry != null) state.geometry.submit(poseStack, collector);
        if (state.innerCore != null) state.innerCore.submitTinted(poseStack, collector, state.innerMat, state.innerColour, state.innerLight);
        for (CachedModel.Placed piece : state.pieces) piece.submit(poseStack, collector);
    }

    // DA #518: the core and stabilizer sphere models captured once in their own space and placed with the same CCL
    // matrices through the pose (they were run through CCL every frame). Colours, light and overlay as the old code
    // left them in CCRenderState; shader parameters are taken each frame as before. The beams are still built each frame.
    private CachedModel innerCoreModel, fancyCoreModel, stabInnerModel, stabOuterModel;
    private final CachedModel[] legacyCoreModel = new CachedModel[2];

    private static CachedModel capture(CCModel model, RenderType type, int baseColour, int brightness, int overlay) {
        return CachedModel.capture(buffers -> {
            CCRenderState ccrs = CCRenderState.instance();
            ccrs.reset();
            ccrs.overlay = overlay;
            ccrs.baseColour = baseColour;
            ccrs.brightness = brightness;
            ccrs.bind(type, buffers);
            DEModelEmission.render(model, ccrs, new Matrix4());
        });
    }

    /** CCRenderState.reset()'s values, which the outer core and the spheres were drawn with. */
    private static int resetOverlay() {
        CCRenderState ccrs = CCRenderState.instance();
        ccrs.reset();
        return ccrs.overlay;
    }

    private static int resetBrightness() {
        CCRenderState ccrs = CCRenderState.instance();
        ccrs.reset();
        return ccrs.brightness;
    }

    private static int resetColour() {
        CCRenderState ccrs = CCRenderState.instance();
        ccrs.reset();
        return ccrs.baseColour;
    }

    private void extractCached(TileEnergyCore te, float partialTicks, State state) {
        if (!com.brandon3055.draconicevolution.DEConfig.blockEffectRendering) return; // client safety switch (eli.5)
        if (!te.active.get()) {
            return;
        }
        Matrix4 mat = new Matrix4();
        float rotation = (ClientEventHandler.elapsedTicks + partialTicks) / 2F;
        double scale = SCALES[te.tier.get() - 1];

        // Inner core (renderInnerCore)
        int brightness = (int) Math.abs(Math.sin((float) ClientEventHandler.elapsedTicks / 100f) * 100f);
        if (innerCoreModel == null) innerCoreModel = capture(modelEnergyCore, innerCoreType, -1, 0,
                net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
        Matrix4 coreMat = mat.copy();
        coreMat.translate(Vector3.CENTER);
        coreMat.scale(scale * -0.65, scale * -0.65, scale * -0.65);
        coreMat.rotate(rotation * MathHelper.torad, new Vector3(0F, 1F, 0.5F).normalize());
        state.innerCore = innerCoreModel;
        state.innerMat = coreMat.toMatrix4f();
        state.innerColour = te.getColour();
        state.innerLight = 140 + brightness;

        // Outer core
        if (te.legacyRender.get()) {
            int t8 = te.tier.get() == 8 ? 1 : 0;
            if (legacyCoreModel[t8] == null) legacyCoreModel[t8] = capture(modelEnergyCore, outerCoreType,
                    t8 == 1 ? Colour.packRGBA(0.95F, 0.45F, 0F, 1F) : Colour.packRGBA(0.2F, 1F, 1F, 1F), resetBrightness(), resetOverlay());
            Matrix4 overlayMatRef = mat.copy();
            overlayMatRef.translate(0.5, 0.5, 0.5);
            overlayMatRef.scale(scale * -0.7, scale * -0.7, scale * -0.7);
            overlayMatRef.rotate(rotation * 0.5F * MathHelper.torad, new Vector3(0F, -1F, -0.5F).normalize());
            state.pieces.add(new CachedModel.Placed(legacyCoreModel[t8].frame(), overlayMatRef.toMatrix4f()));
        } else {
            setFancyUniforms(te);
            if (fancyCoreModel == null) fancyCoreModel = capture(modelEnergyCore, coreShaderType, resetColour(), resetBrightness(), resetOverlay());
            Matrix4 overlayMat = mat.copy();
            overlayMat.translate(Vector3.CENTER);
            overlayMat.scale(scale * -0.7, scale * -0.7, scale * -0.7);
            overlayMat.rotate(rotation * 0.5F * MathHelper.torad, new Vector3(0F, -1F, -0.5F).normalize());
            state.pieces.add(new CachedModel.Placed(fancyCoreModel.frame(), overlayMat.toMatrix4f()));
        }

        // Stabilizers (renderStabilizers)
        if (!te.stabilizersValid.get()) {
            return;
        }
        if (stabInnerModel == null) stabInnerModel = capture(modelStabilizerSphere, innerStabType, 0x00FFFFFF, 240, resetOverlay());
        if (stabOuterModel == null) stabOuterModel = capture(modelStabilizerSphere, outerStabType, 0x00FFFF7F, 240, resetOverlay());
        for (ManagedPos posOffset : te.stabilizerPositions) {
            Matrix4 smat = mat.copy();
            smat.translate(-posOffset.get().getX() + 0.5, -posOffset.get().getY() + 0.5, -posOffset.get().getZ() + 0.5);
            Direction facing = Direction.getNearest(posOffset.get(), Direction.NORTH);
            if (facing.getAxis() == Direction.Axis.X || facing.getAxis() == Direction.Axis.Y) {
                smat.rotate(-90F * MathHelper.torad, new Vector3(-facing.getStepY(), facing.getStepX(), 0).normalize());
            } else if (facing == Direction.SOUTH) {
                smat.rotate(180F * MathHelper.torad, new Vector3(0, 1, 0).normalize());
            }
            smat.rotate(90F * MathHelper.torad, new Vector3(1, 0, 0).normalize());

            ExtractedModel.Capture beams = new ExtractedModel.Capture();
            renderStabilizerBeam(te, smat, beams, posOffset.get(), partialTicks);
            state.pieces.add(new CachedModel.Placed(beams.finish(), null));
            if (te.tier.get() >= 5) {
                smat.scale(-1.2F, -0.5F, -1.2F);
            } else {
                smat.scale(-0.45, -0.45, -0.45);
            }
            Matrix4 innerMat = smat.copy();
            innerMat.scale(0.9F, 0.9F, 0.9F);
            innerMat.rotate((ClientEventHandler.elapsedTicks + partialTicks) * MathHelper.torad, new Vector3(0, -1, 0));
            state.pieces.add(new CachedModel.Placed(stabInnerModel.frame(), innerMat.toMatrix4f()));
            smat.scale(1.1F, 1.1F, 1.1F);
            smat.rotate((ClientEventHandler.elapsedTicks + partialTicks) * 0.5F * MathHelper.torad, new Vector3(0, 1, 0));
            state.pieces.add(new CachedModel.Placed(stabOuterModel.frame(), smat.toMatrix4f()));
        }
    }

    public void renderInnerCore(TileEnergyCore te, CCRenderState ccrs, Matrix4 mat, MultiBufferSource getter, float partialTicks, float rotation, double scale) {
        int brightness = (int) Math.abs(Math.sin((float) ClientEventHandler.elapsedTicks / 100f) * 100f);
        ccrs.baseColour = te.getColour();
        ccrs.brightness = 140 + brightness;
        ccrs.bind(innerCoreType, getter);
        Matrix4 coreMat = mat.copy();
        coreMat.translate(Vector3.CENTER);
        coreMat.scale(scale * -0.65, scale * -0.65, scale * -0.65);
        coreMat.rotate(rotation * MathHelper.torad, new Vector3(0F, 1F, 0.5F).normalize());
        DEModelEmission.render(modelEnergyCore, ccrs, coreMat);
    }

    public void renderFancyOuterCore(TileEnergyCore te, CCRenderState ccrs, Matrix4 mat, MultiBufferSource getter, float partialTicks, float rotation, double scale) {
        setFancyUniforms(te);
        ccrs.bind(coreShaderType, getter);
        Matrix4 overlayMat = mat.copy();
        overlayMat.translate(Vector3.CENTER);
        overlayMat.scale(scale * -0.7, scale * -0.7, scale * -0.7);
        overlayMat.rotate(rotation * 0.5F * MathHelper.torad, new Vector3(0F, -1F, -0.5F).normalize());
        DEModelEmission.render(modelEnergyCore, ccrs, overlayMat);
    }

    private static void setFancyUniforms(TileEnergyCore te) {
        DEShaders.energyCoreActivation.glUniform1f(1);
        boolean t8 = te.tier.get() == 8;

        float[] frame;
        float[] triangle;
        float[] effect;

        if (te.customColour.get()) {
            frame = unpack(te.frameColour.get());
            triangle = unpack(te.innerColour.get());
            effect = unpack(te.effectColour.get());
        } else {
            frame = unpack(t8 ? TileEnergyCore.DEFAULT_FRAME_COLOUR_T8 : TileEnergyCore.DEFAULT_FRAME_COLOUR);
            triangle = unpack(t8 ? TileEnergyCore.DEFAULT_TRIANGLE_COLOUR_T8 : TileEnergyCore.DEFAULT_TRIANGLE_COLOUR);
            effect = unpack(t8 ? TileEnergyCore.DEFAULT_EFFECT_COLOUR_T8 : TileEnergyCore.DEFAULT_EFFECT_COLOUR);
        }

        DEShaders.energyCoreFrameColour.glUniform3f(frame[0], frame[1], frame[2]);
        DEShaders.energyCoreRotTriColour.glUniform3f(triangle[0], triangle[1], triangle[2]);
        DEShaders.energyCoreEffectColour.glUniform3f(effect[0], effect[1], effect[2]);
    }

    public void renderLegacyOuterCore(TileEnergyCore te, CCRenderState ccrs, Matrix4 mat, MultiBufferSource getter, float partialTicks, float rotation, double scale) {
        if (te.tier.get() == 8) {
            ccrs.baseColour = Colour.packRGBA(0.95F, 0.45F, 0F, 1F);
        } else {
            ccrs.baseColour = Colour.packRGBA(0.2F, 1F, 1F, 1F);
        }

        ccrs.bind(outerCoreType, getter);
        Matrix4 overlayMatRef = mat.copy();
        overlayMatRef.translate(0.5, 0.5, 0.5);
        overlayMatRef.scale(scale * -0.7, scale * -0.7, scale * -0.7);
        overlayMatRef.rotate(rotation * 0.5F * MathHelper.torad, new Vector3(0F, -1F, -0.5F).normalize());
        DEModelEmission.render(modelEnergyCore, ccrs, overlayMatRef);
    }

    private void renderStabilizers(TileEnergyCore te, CCRenderState ccrs, Matrix4 matrix4, MultiBufferSource getter, float partialTick) {
        if (!te.stabilizersValid.get()) {
            return;
        }

        for (ManagedPos posOffset : te.stabilizerPositions) {
            Matrix4 mat = matrix4.copy();
            mat.translate(-posOffset.get().getX() + 0.5, -posOffset.get().getY() + 0.5, -posOffset.get().getZ() + 0.5);

            // Upstream: Direction.getNearest(x, y, z) of the stabilizer offset. 26.1 only has the overload with a
            // fallback; the port passed (0, 0, 0), which always returned the fallback, so every beam pointed north.
            Direction facing = Direction.getNearest(posOffset.get(), Direction.NORTH);
            if (facing.getAxis() == Direction.Axis.X || facing.getAxis() == Direction.Axis.Y) {
                mat.rotate(-90F * MathHelper.torad, new Vector3(-facing.getStepY(), facing.getStepX(), 0).normalize());
            } else if (facing == Direction.SOUTH) {
                mat.rotate(180F * MathHelper.torad, new Vector3(0, 1, 0).normalize());
            }

            mat.rotate(90F * MathHelper.torad, new Vector3(1, 0, 0).normalize());

            ccrs.baseColour = 0xFFFFFFFF;
            renderStabilizerBeam(te, mat, getter, posOffset.get(), partialTick);
            if (te.tier.get() >= 5) {
                mat.scale(-1.2F, -0.5F, -1.2F);
            } else {
                mat.scale(-0.45, -0.45, -0.45);
            }

            Matrix4 innerMat = mat.copy();
            innerMat.scale(0.9F, 0.9F, 0.9F);
            ccrs.baseColour = 0x00FFFFFF;
            ccrs.brightness = 240;
            innerMat.rotate((ClientEventHandler.elapsedTicks + partialTick) * MathHelper.torad, new Vector3(0, -1, 0));
            ccrs.bind(innerStabType, getter);
            DEModelEmission.render(modelStabilizerSphere, ccrs, innerMat);

            mat.scale(1.1F, 1.1F, 1.1F);
            ccrs.baseColour = 0x00FFFF7F;
            ccrs.brightness = 240;
            mat.rotate((ClientEventHandler.elapsedTicks + partialTick) * 0.5F * MathHelper.torad, new Vector3(0, 1, 0));
            ccrs.bind(outerStabType, getter);
            DEModelEmission.render(modelStabilizerSphere, ccrs, mat);
        }
    }

    private void renderStabilizerBeam(TileEnergyCore te, Matrix4 matrix4, MultiBufferSource getter, BlockPos vec, float partialTick) {
        Matrix4 innerMat = matrix4.copy();
        VertexConsumer builder = new TransformingVertexConsumer(getter.getBuffer(beamType), innerMat);
        innerMat.rotate(180 * MathHelper.torad, new Vector3(0, 0, 1));

        float beamLength = Math.abs(vec.getX() + vec.getY() + vec.getZ()) - 0.5F;
        float time = ClientEventHandler.elapsedTicks + partialTick;
        double rotation = (double) time * 0.025D * -1.5D;
        float beamMotion = -time * 0.2F - (float) MathHelper.floor(-time * 0.1F);

        //region Render Inner Beam
        float scale = 0.2F;
        float d7 = 0.5F + (float) Math.cos(rotation + 2.356194490192345F) * scale;  //x point 1
        float d9 = 0.5F + (float) Math.sin(rotation + 2.356194490192345F) * scale;  //z point 1
        float d11 = 0.5F + (float) Math.cos(rotation + (Math.PI / 4F)) * scale;        //x point 2
        float d13 = 0.5F + (float) Math.sin(rotation + (Math.PI / 4F)) * scale;     //z point 2
        float d15 = 0.5F + (float) Math.cos(rotation + 3.9269908169872414F) * scale;//Dist from x-3
        float d17 = 0.5F + (float) Math.sin(rotation + 3.9269908169872414F) * scale;
        float d19 = 0.5F + (float) Math.cos(rotation + 5.497787143782138F) * scale;
        float d21 = 0.5F + (float) Math.sin(rotation + 5.497787143782138F) * scale;
        float texXMin = 0.0F;
        float texXMax = 1.0F;
        float d28 = (-1.0F + beamMotion);
        float texHeight = beamLength * (0.5F / scale) + d28;

        if (te.tier.get() >= 5) {
            innerMat.scale(3.5, 1, 3.5);
        }
        innerMat.translate(-0.5, 0, -0.5);

        builder.addVertex(d7, beamLength, d9).setColor(-1).setUv(texXMax, texHeight);
        builder.addVertex(d7, 0, d9).setColor(-1).setUv(texXMax, d28);
        builder.addVertex(d11, 0, d13).setColor(-1).setUv(texXMin, d28);
        builder.addVertex(d11, beamLength, d13).setColor(-1).setUv(texXMin, texHeight);

        builder.addVertex(d19, beamLength, d21).setColor(-1).setUv(texXMax, texHeight);
        builder.addVertex(d19, 0, d21).setColor(-1).setUv(texXMax, d28);
        builder.addVertex(d15, 0, d17).setColor(-1).setUv(texXMin, d28);
        builder.addVertex(d15, beamLength, d17).setColor(-1).setUv(texXMin, texHeight);

        builder.addVertex(d11, beamLength, d13).setColor(-1).setUv(texXMax, texHeight);
        builder.addVertex(d11, 0, d13).setColor(-1).setUv(texXMax, d28);
        builder.addVertex(d19, 0, d21).setColor(-1).setUv(texXMin, d28);
        builder.addVertex(d19, beamLength, d21).setColor(-1).setUv(texXMin, texHeight);

        builder.addVertex(d15, beamLength, d17).setColor(-1).setUv(texXMax, texHeight);
        builder.addVertex(d15, 0, d17).setColor(-1).setUv(texXMax, d28);
        builder.addVertex(d7, 0, d9).setColor(-1).setUv(texXMin, d28);
        builder.addVertex(d7, beamLength, d9).setColor(-1).setUv(texXMin, texHeight);

        rotation += 0.77f;
        d7 = 0.5F + (float) Math.cos(rotation + 2.356194490192345F) * scale;
        d9 = 0.5F + (float) Math.sin(rotation + 2.356194490192345F) * scale;
        d11 = 0.5F + (float) Math.cos(rotation + (Math.PI / 4F)) * scale;
        d13 = 0.5F + (float) Math.sin(rotation + (Math.PI / 4F)) * scale;
        d15 = 0.5F + (float) Math.cos(rotation + 3.9269908169872414F) * scale;
        d17 = 0.5F + (float) Math.sin(rotation + 3.9269908169872414F) * scale;
        d19 = 0.5F + (float) Math.cos(rotation + 5.497787143782138F) * scale;
        d21 = 0.5F + (float) Math.sin(rotation + 5.497787143782138F) * scale;

        d28 = (-1F + (beamMotion * 1));
        texHeight = beamLength * (0.5F / scale) + d28;

        builder.addVertex(d7, beamLength, d9).setColor(-1).setUv(texXMax, texHeight);
        builder.addVertex(d7, 0, d9).setColor(-1).setUv(texXMax, d28);
        builder.addVertex(d11, 0, d13).setColor(-1).setUv(texXMin, d28);
        builder.addVertex(d11, beamLength, d13).setColor(-1).setUv(texXMin, texHeight);

        builder.addVertex(d19, beamLength, d21).setColor(-1).setUv(texXMax, texHeight);
        builder.addVertex(d19, 0, d21).setColor(-1).setUv(texXMax, d28);
        builder.addVertex(d15, 0, d17).setColor(-1).setUv(texXMin, d28);
        builder.addVertex(d15, beamLength, d17).setColor(-1).setUv(texXMin, texHeight);

        builder.addVertex(d11, beamLength, d13).setColor(-1).setUv(texXMax, texHeight);
        builder.addVertex(d11, 0, d13).setColor(-1).setUv(texXMax, d28);
        builder.addVertex(d19, 0, d21).setColor(-1).setUv(texXMin, d28);
        builder.addVertex(d19, beamLength, d21).setColor(-1).setUv(texXMin, texHeight);

        builder.addVertex(d15, beamLength, d17).setColor(-1).setUv(texXMax, texHeight);
        builder.addVertex(d15, 0, d17).setColor(-1).setUv(texXMax, d28);
        builder.addVertex(d7, 0, d9).setColor(-1).setUv(texXMin, d28);
        builder.addVertex(d7, beamLength, d9).setColor(-1).setUv(texXMin, texHeight);
        //endregion

        Matrix4 outerMat = matrix4.copy();
        builder = new TransformingVertexConsumer(getter.getBuffer(TileRenderPipelines.newOuterBeam()), outerMat);
        outerMat.rotate(180 * MathHelper.torad, new Vector3(0, 0, 1));

        //region Render Outer Beam
        outerMat.rotate(90 * MathHelper.torad, new Vector3(-1, 0, 0));
        outerMat.rotate(45 * MathHelper.torad, new Vector3(0, 0, 1));
        outerMat.translate(0, 0, 0.4);

        int sides = 4;
        float enlarge = 0.35F;
        if (te.tier.get() >= 5) {
            sides = 12;
            enlarge = 0.5F + ((te.tier.get() - 5) * 0.1F);
            outerMat.rotate((ClientEventHandler.elapsedTicks + partialTick) * 0.6F * MathHelper.torad, new Vector3(0, 0, -1));
            outerMat.scale(3.5, 3.5, 1);
        }

        for (int i = 0; i <= sides; i++) {
            float verX = (float) Math.sin((float) (i % sides) * (float) Math.PI * 2F / (float) sides) * 1F;
            float verY = (float) Math.cos((float) (i % sides) * (float) Math.PI * 2F / (float) sides) * 1F;
            builder.addVertex(verX * 0.35F, verY * 0.35F, 0.0F).setColor(255, 255, 255, 32).setColor(-1).setUv(i, (beamMotion * 2));
            builder.addVertex(verX * enlarge, verY * enlarge, beamLength).setColor(255, 255, 255, 32).setColor(-1).setUv(i, beamLength + (beamMotion * 2));
        }
    }

    @Override
    public int getViewDistance() {
        return com.brandon3055.draconicevolution.DEConfig.effectViewDistance(256);
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    private static float[] unpack(int colour) {
        return new float[]{((colour >> 16) & 0xFF) / 255F, ((colour >> 8) & 0xFF) / 255F, (colour & 0xFF) / 255F};
    }

    @Override
    public AABB getRenderBoundingBox(TileEnergyCore blockEntity) {
        BlockPos pos = blockEntity.getBlockPos();
        return new AABB(pos.getX() - 14, pos.getY() - 14, pos.getZ() - 14, pos.getX() + 15, pos.getY() + 15, pos.getZ() + 15);
    }
}
