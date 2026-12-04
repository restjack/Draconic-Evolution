package com.brandon3055.draconicevolution.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

/**
 * eli.8: one shared block-state-to-model cache for the "effects off" renderers (structure blocks and the plain
 * energy core). A tier 8 core has ~1,160 structure blocks that all draw the same few models, so they share one
 * resolved model per block state instead of each tile keeping (and periodically rebuilding) its own.
 * Cleared by a reload listener (DEClient.onResourceReload), so a resource-pack change is picked up.
 * Render thread only.
 */
public final class StructureModelCache {
    private static final BlockDisplayContext DISPLAY = BlockDisplayContext.create();
    private static final Map<BlockState, BlockModelRenderState> MODELS = new HashMap<>();

    private StructureModelCache() {}

    public static BlockModelRenderState get(BlockState state) {
        BlockModelRenderState model = MODELS.get(state);
        if (model == null) {
            model = new BlockModelRenderState();
            Minecraft.getInstance().getBlockModelResolver().update(model, state, DISPLAY);
            MODELS.put(state, model);
        }
        return model;
    }

    public static void clear() {
        MODELS.clear();
    }
}
