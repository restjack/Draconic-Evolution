package com.brandon3055.draconicevolution.client.render.tile;

import codechicken.lib.math.MathHelper;
import codechicken.lib.render.CCModel;
import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.lighting.LightModel;
import codechicken.lib.render.model.OBJParser;
import codechicken.lib.vec.Matrix4;
import codechicken.lib.vec.Rotation;
import codechicken.lib.vec.Scale;
import codechicken.lib.vec.Vector3;
import codechicken.lib.vec.uv.IconTransformation;
import com.brandon3055.draconicevolution.DraconicEvolution;
import com.brandon3055.draconicevolution.blocks.machines.Generator;
import com.brandon3055.draconicevolution.blocks.tileentity.TileGenerator;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.resources.model.sprite.SpriteGetter;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.InventoryMenu;

import java.util.Map;

/**
 * Created by brandon3055 on 1/3/20.
 */
public class RenderTileGenerator implements BlockEntityRenderer<TileGenerator, RenderTileGenerator.State> {

    private static final RenderType MODEL_TYPE = RenderTypes.entitySolid(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
    private static final Identifier GEN_TEXTURE = Identifier.fromNamespaceAndPath(DraconicEvolution.MODID, "block/generator/generator_2");
    private final CCModel fanModel;
    private final SpriteGetter sprites;

    public RenderTileGenerator(BlockEntityRendererProvider.Context context) {
        sprites = context.sprites();
        Map<String, CCModel> map = new OBJParser(Identifier.fromNamespaceAndPath(DraconicEvolution.MODID, "models/block/generator/generator_fan.obj")).quads().ignoreMtl().parse();
        fanModel = CCModel.combine(map.values()).backfacedCopy();
    }

    public static class State extends BlockEntityRenderState {
        float facing;
        double rotation;
    }

    @Override
    public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(TileGenerator tile, State state, float partialTicks, Vec3 cameraPosition,
                                   ModelFeatureRenderer.CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(tile, state, partialTicks, cameraPosition, breakProgress);
        state.facing = tile.getBlockState().getValue(Generator.FACING).getOpposite().toYRot();
        state.rotation = tile.rotation + tile.rotationSpeed * partialTicks;
    }

    // DA #518: the fan model run through CCL once (sprite UVs applied, colour before lighting, normals) instead of
    // through the whole pipeline with new IconTransformation / SpriteId / Rotation / Scale objects every frame. Each
    // frame only the vertices are placed with the same CCL matrix and lit with CCL's standard light model, in the same
    // order as the old pipeline ran them (light on the model normal or on the placed one, by CCL's operation order).
    private static final SpriteId SPRITE_ID = new SpriteId(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS, GEN_TEXTURE);
    private TextureAtlasSprite cachedSprite;
    private float[] fan; // x, y, z, u, v, nx, ny, nz per vertex
    private int[] fanColour;
    private int[] fanLit;  // lit colours when CCL lights the model-space normal (before the matrix)
    private static final boolean LIGHT_BEFORE_TRANSFORM = LightModel.operationIndex < codechicken.lib.vec.Transformation.operationIndex;

    private void cacheFan(TextureAtlasSprite sprite) {
        com.brandon3055.brandonscore.client.render.ExtractedModel.Capture capture = new com.brandon3055.brandonscore.client.render.ExtractedModel.Capture();
        CCRenderState ccrs = CCRenderState.instance();
        ccrs.reset();
        ccrs.bind(MODEL_TYPE, capture);
        ccrs.overlay = net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY;
        com.brandon3055.draconicevolution.client.render.DEModelEmission.render(fanModel, ccrs, new IconTransformation(sprite), new Matrix4());
        java.util.List<com.brandon3055.brandonscore.client.render.ExtractedModel.Vertex> verts = capture.finish().batches().getFirst().vertices();
        float[] g = new float[verts.size() * 8];
        int[] c = new int[verts.size()], lit = new int[verts.size()];
        Vector3 n = new Vector3();
        for (int i = 0; i < verts.size(); i++) {
            var v = verts.get(i);
            g[i * 8] = v.x(); g[i * 8 + 1] = v.y(); g[i * 8 + 2] = v.z(); g[i * 8 + 3] = v.u(); g[i * 8 + 4] = v.v();
            g[i * 8 + 5] = v.nx(); g[i * 8 + 6] = v.ny(); g[i * 8 + 7] = v.nz();
            c[i] = argbToRgba(v.color());
            lit[i] = LightModel.standardLightModel.apply(c[i], n.set(v.nx(), v.ny(), v.nz()));
        }
        fan = g;
        fanColour = c;
        fanLit = lit;
        cachedSprite = sprite;
    }

    private static int argbToRgba(int argb) { return argb << 8 | argb >>> 24; }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        TextureAtlasSprite sprite = sprites.get(SPRITE_ID);
        if (sprite != cachedSprite || fan == null) cacheFan(sprite);
        float[] g = fan;
        int[] colours = fanColour, lit = fanLit;
        int light = state.lightCoords;
        float facing = state.facing;
        double rotation = state.rotation;
        collector.submitCustomGeometry(poseStack, MODEL_TYPE, (pose, vertices) -> {
            Matrix4 mat = new Matrix4(pose);
            mat.translate(Vector3.CENTER);
            mat.apply(new Rotation(facing * -MathHelper.torad, 0, 1, 0));
            mat.apply(new Scale(0.0625));
            mat.apply(new Rotation(rotation, 1, 0, 0).at(new Vector3(0, -1.5, -4.5)));
            Vector3 p = new Vector3(), n = new Vector3();
            for (int i = 0, o = 0; o + 7 < g.length; i++, o += 8) {
                p.set(g[o], g[o + 1], g[o + 2]);
                mat.apply(p);
                n.set(g[o + 5], g[o + 6], g[o + 7]);
                mat.applyN(n);
                int rgba = LIGHT_BEFORE_TRANSFORM ? lit[i] : LightModel.standardLightModel.apply(colours[i], n);
                vertices.addVertex((float) p.x, (float) p.y, (float) p.z)
                        .setColor(rgba >>> 24, (rgba >>> 16) & 255, (rgba >>> 8) & 255, rgba & 255)
                        .setUv(g[o + 3], g[o + 4])
                        .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                        .setLight(light)
                        .setNormal((float) n.x, (float) n.y, (float) n.z);
            }
        });
    }
}
