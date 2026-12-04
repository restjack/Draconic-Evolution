package com.brandon3055.draconicevolution.blocks.tileentity;

import com.brandon3055.brandonscore.blocks.TileBCore;

import com.brandon3055.brandonscore.lib.IInteractTile;

import com.brandon3055.brandonscore.lib.datamanager.DataFlags;

import com.brandon3055.brandonscore.lib.datamanager.ManagedBool;

import com.brandon3055.brandonscore.lib.datamanager.ManagedPos;

import com.brandon3055.brandonscore.lib.datamanager.ManagedResource;

import com.brandon3055.draconicevolution.blocks.StructureBlock;

import com.brandon3055.draconicevolution.init.DEContent;

import java.util.Objects;

import net.minecraft.core.BlockPos;

import net.minecraft.core.registries.BuiltInRegistries;

import net.minecraft.resources.Identifier;

import net.minecraft.world.InteractionHand;

import net.minecraft.world.InteractionResult;

import net.minecraft.world.entity.player.Player;

import net.minecraft.world.level.block.Block;

import net.minecraft.world.level.block.Blocks;

import net.minecraft.world.level.block.entity.BlockEntity;

import net.minecraft.world.level.block.state.BlockState;

import net.minecraft.world.phys.BlockHitResult;

import net.minecraft.world.phys.shapes.CollisionContext;

import net.minecraft.world.phys.shapes.Shapes;

import net.minecraft.world.phys.shapes.VoxelShape;



import org.jetbrains.annotations.Nullable;


import net.neoforged.neoforge.client.event.ExtractBlockOutlineRenderStateEvent; // port-26.1.2: RenderHighlightEvent удалён


/**
 * Created by brandon3055 on 16/08/2022
 */
public class TileStructureBlock extends TileBCore implements IInteractTile {

    public final ManagedPos controllerOffset = register(new ManagedPos("controller_offset", (BlockPos) null, DataFlags.SAVE_NBT_SYNC_TILE, DataFlags.SYNC_ON_SET));
    public final ManagedResource blockName = register(new ManagedResource("block_name", DataFlags.SAVE_NBT_SYNC_TILE, DataFlags.SYNC_ON_SET));
    public final ManagedBool reverting = register(new ManagedBool("reverting", DataFlags.SAVE_NBT));

    public TileStructureBlock(BlockPos pos, BlockState state) {
        super(DEContent.TILE_STRUCTURE_BLOCK.get(), pos, state);
        enableTileDebug();
    }

    public void setController(MultiBlockController controller) {
        controllerOffset.set(worldPosition.subtract(((BlockEntity) controller).getBlockPos()));
    }

    @Override
    public void tick() {
        super.tick();
    }

    @Nullable
    private BlockPos getControllerPos() {
        return controllerOffset.get() == null ? null : worldPosition.subtract(Objects.requireNonNull(controllerOffset.get()));
    }

    @Nullable
    public MultiBlockController getController() {
        BlockPos pos = getControllerPos();
        if (pos != null) {
            BlockEntity tile = level.getBlockEntity(pos);
            if (tile instanceof MultiBlockController) {
                return (MultiBlockController) tile;
            }
        }

        debug("Structure Block: Reverting because controller not found");
        revert();
        return null;
    }

    /** Client-only render hint for RenderTileStructureBlock (effects off): true when every side is covered by an
     * opaque block or another opaque structure block, so this one can't be seen. Re-checked on a stagger. */
    public boolean renderEnclosed;
    public long renderEnclosedCheck = Long.MIN_VALUE;

    /** True when all 6 neighbours occlude: an opaque block, or a structure block standing in for an opaque block. */
    public boolean isEnclosed() {
        if (level == null) return false;
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
            BlockPos pos = worldPosition.relative(dir);
            BlockState state = level.getBlockState(pos);
            if (state.canOcclude()) continue;
            if (state.is(DEContent.STRUCTURE_BLOCK.get()) && level.getBlockEntity(pos) instanceof TileStructureBlock other
                    && other.getOriginalBlock().defaultBlockState().canOcclude()) continue;
            return false;
        }
        return true;
    }

    public Block getOriginalBlock() {
        Identifier name = blockName.get();
        if (name != null) {
            return BuiltInRegistries.BLOCK.getValue(name);
        }
        return Blocks.AIR;
    }

    public void revert() {
        if (level.isClientSide()) {
            return;
        }

        StructureBlock.buildingLock = true;
        level.scheduleTick(worldPosition, DEContent.STRUCTURE_BLOCK.get(), 1);
        reverting.set(true);
        StructureBlock.buildingLock = false;
    }

    public void doRevert() {
        if (reverting.get()) {
            debug("Tile Structure Block: doRevert");
//            if (debugEnabled()) LogHelper.bigInfo("Trace");
            Block block = getOriginalBlock();
            if (block != null && block != Blocks.AIR) {
                level.setBlockAndUpdate(worldPosition, block.defaultBlockState());
                return;
            }

            level.removeBlock(worldPosition, false);
        }
    }

    @Override
    public InteractionResult onBlockUse(BlockState state, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        MultiBlockController controller = getController();
        if (controller != null) {
            return controller.handleRemoteClick(player, hit);
        }
        return InteractionResult.PASS;
    }

    public VoxelShape getShape(CollisionContext context) {
        MultiBlockController controller = getController();
        return controller == null ? Shapes.empty() : controller.getShapeForPart(getBlockPos(), context);
    }

    public boolean renderSelectionBox(ExtractBlockOutlineRenderStateEvent event) {
        MultiBlockController controller = getController();
        return controller == null || controller.renderSelectionBox(event);
    }
}
