package com.brandon3055.draconicevolution.blocks.tileentity;

import net.minecraft.server.level.ServerLevel;

import codechicken.lib.colour.Colour;

import codechicken.lib.data.MCDataInput;

import com.brandon3055.brandonscore.api.power.IOTracker;

import com.brandon3055.brandonscore.blocks.TileBCore;

import com.brandon3055.brandonscore.capability.CapabilityOP;

import com.brandon3055.brandonscore.lib.IInteractTile;

import com.brandon3055.brandonscore.lib.datamanager.*;

import com.brandon3055.brandonscore.multiblock.*;

import com.brandon3055.brandonscore.utils.FacingUtils;

import com.brandon3055.draconicevolution.DEConfig;

import com.brandon3055.draconicevolution.DraconicEvolution;

import com.brandon3055.draconicevolution.blocks.machines.EnergyCore;

import com.brandon3055.draconicevolution.init.DEContent;

import com.brandon3055.draconicevolution.inventory.EnergyCoreMenu;

import com.brandon3055.draconicevolution.lib.MultiBlockBuilder;

import com.brandon3055.draconicevolution.lib.OPStorageOP;

import java.util.ArrayList;

import java.util.List;

import java.util.Map;

import java.util.UUID;

import net.minecraft.ChatFormatting;

import net.minecraft.core.BlockPos;

import net.minecraft.core.Direction;

import net.minecraft.core.registries.BuiltInRegistries;

import net.minecraft.network.chat.Component;

import net.minecraft.resources.Identifier;

import net.minecraft.server.level.ServerPlayer;

import net.minecraft.world.InteractionHand;

import net.minecraft.world.InteractionResult;

import net.minecraft.world.MenuProvider;

import net.minecraft.world.entity.player.Inventory;

import net.minecraft.world.entity.player.Player;

import net.minecraft.world.inventory.AbstractContainerMenu;

import net.minecraft.world.item.ItemStack;

import net.minecraft.world.level.block.entity.BlockEntity;

import net.minecraft.world.level.block.state.BlockState;

import net.minecraft.world.phys.BlockHitResult;

import net.minecraft.world.phys.shapes.CollisionContext;

import net.minecraft.world.phys.shapes.Shapes;

import net.minecraft.world.phys.shapes.VoxelShape;

import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

import org.jetbrains.annotations.Nullable;

import static com.brandon3055.brandonscore.lib.datamanager.DataFlags.*;


import net.neoforged.neoforge.client.event.ExtractBlockOutlineRenderStateEvent; // port-26.1.2: RenderHighlightEvent удалён




/**
 * Created by brandon3055 on 30/3/2016.
 */
public class TileEnergyCore extends TileBCore implements MenuProvider, IInteractTile, MultiBlockController {
    public static final int MAX_TIER = 8;
    public static final int MSG_TOGGLE_ACTIVATION = 1;
    public static final int MSG_BUILD_CORE = 2;
    public static final int MSG_RATE_HISTORY = 10;
    public static final int ADV_STABILIZER_TIER = 5;
    public static final int MAX_STABILIZER_DIST = 16;

    public static final int DEFAULT_FRAME_COLOUR = 0x191919;
    public static final int DEFAULT_TRIANGLE_COLOUR = 0x660099;
    public static final int DEFAULT_EFFECT_COLOUR = 0x00f2f2;

    public static final int DEFAULT_FRAME_COLOUR_T8 = 0x191919;
    public static final int DEFAULT_TRIANGLE_COLOUR_T8 = 0xa52600;
    public static final int DEFAULT_EFFECT_COLOUR_T8 = 0xff7f00;

    public final ManagedByte tier = register(new ManagedByte("tier", (byte) 1, SAVE_NBT_SYNC_TILE, CLIENT_CONTROL));
    public final ManagedBool active = register(new ManagedBool("active", SAVE_NBT_SYNC_TILE));
    public final ManagedBool coreValid = register(new ManagedBool("core_valid", SAVE_NBT_SYNC_TILE)); //The core structure is valid
    public final ManagedBool stabilizersValid = register(new ManagedBool("stabilizers_valid", SAVE_NBT_SYNC_TILE)); //The stabilizer configuration is valid.
    public final ManagedPos[] stabilizerPositions = new ManagedPos[4]; //Relative stabilizer positions

    public final ManagedBool buildGuide = register(new ManagedBool("build_guide", SAVE_NBT_SYNC_TILE, CLIENT_CONTROL));
    public final ManagedFloat fillPercent = register(new ManagedFloat("fill_percent", 0, SYNC_TILE)); //Not saved just for rendering.
    public final ManagedString energyTarget = register(new ManagedString("user_target", SAVE_NBT_SYNC_CONTAINER, CLIENT_CONTROL));

    //Custom Rendering
    public final ManagedBool legacyRender = register(new ManagedBool("legacy_render", false, SAVE_NBT_SYNC_TILE, CLIENT_CONTROL));
    public final ManagedBool customColour = register(new ManagedBool("custom_colour", false, SAVE_NBT_SYNC_TILE, CLIENT_CONTROL));
    public final ManagedInt frameColour = register(new ManagedInt("frame_colour", DEFAULT_FRAME_COLOUR, SAVE_NBT_SYNC_TILE, CLIENT_CONTROL));
    public final ManagedInt innerColour = register(new ManagedInt("inner_colour", DEFAULT_TRIANGLE_COLOUR, SAVE_NBT_SYNC_TILE, CLIENT_CONTROL));
    public final ManagedInt effectColour = register(new ManagedInt("effect_colour", DEFAULT_EFFECT_COLOUR, SAVE_NBT_SYNC_TILE, CLIENT_CONTROL));

    public final ManagedUUID linkUUID = register(new ManagedUUID("link_uuid", (UUID) null, SAVE_NBT));

    // eli.8 Core Monitor (Extras switch coreMonitor): limits for the whole core, set from a monitor. 0 = no limit.
    public final ManagedLong limitIn = register(new ManagedLong("limit_in", SAVE_NBT_SYNC_TILE));
    public final ManagedLong limitOut = register(new ManagedLong("limit_out", SAVE_NBT_SYNC_TILE));
    public final ManagedByte reserve = register(new ManagedByte("reserve", SAVE_NBT_SYNC_TILE)); // % kept back from output
    /** Pylons that used this core recently (server only, not saved; each pylon re-adds itself every tick). */
    public final java.util.Set<BlockPos> pylons = new java.util.HashSet<>();
    /** Core Monitor budget for this tick; journaled so a rolled-back transfer gives its share back. */
    private final com.brandon3055.draconicevolution.lib.CoreBudget budget = new com.brandon3055.draconicevolution.lib.CoreBudget();

    /** How much of {@code want} the pylons may put in this tick. */
    public long allowIn(long want) {
        if (want <= 0 || limitIn.get() <= 0 || !DEConfig.extra("coreMonitor")) return want;
        return budget.allowIn(level.getGameTime(), limitIn.get(), want);
    }

    /** How much of {@code want} the pylons may take out this tick (output limit and reserve). */
    public long allowOut(long want) {
        if (want <= 0 || !DEConfig.extra("coreMonitor")) return want;
        long a = want;
        if (reserve.get() > 0 && !energy.isUnlimited()) {
            a = Math.min(a, Math.max(0, energy.getOPStored() - (long) (energy.getMaxOPStored() * (reserve.get() / 100D))));
        }
        if (limitOut.get() > 0) {
            a = budget.allowOut(level.getGameTime(), limitOut.get(), a);
        }
        return a;
    }

    /** Spend input budget. With a transaction the spend is undone if it rolls back. */
    public void usedIn(long n, @org.jetbrains.annotations.Nullable net.neoforged.neoforge.transfer.transaction.TransactionContext tx) {
        budget.usedIn(level.getGameTime(), limitIn.get(), n, tx);
    }

    /** Spend output budget. With a transaction the spend is undone if it rolls back. */
    public void usedOut(long n, @org.jetbrains.annotations.Nullable net.neoforged.neoforge.transfer.transaction.TransactionContext tx) {
        budget.usedOut(level.getGameTime(), limitOut.get(), n, tx);
    }

    public void usedIn(long n) {
        usedIn(n, null);
    }

    public void usedOut(long n) {
        usedOut(n, null);
    }

    public OPStorageOP energy = new OPStorageOP(this, this::getCapacity);

    private MultiBlockDefinition definitionCache = null;
    private MultiBlockBuilder activeBuilder = null;
    private int defCacheLastTier = 1;

    public TileEnergyCore(BlockPos pos, BlockState state) {
        super(DEContent.TILE_STORAGE_CORE.get(), pos, state);
        capManager.setInternalManaged("energy", CapabilityOP.OP, energy).saveTile().syncContainer();
        energy.setIOTracker(addTickable(new IOTracker()));

        for (int i = 0; i < stabilizerPositions.length; i++) {
            stabilizerPositions[i] = register(new ManagedPos("stabilizer_pos_" + i, (BlockPos) null, SAVE_NBT_SYNC_TILE));
        }
        tier.addValueListener(e -> {
            stabilizersValid.set(false);
            validateStructure();
        });

        energyTarget.setCCSCS();
    }

    public static void register(RegisterCapabilitiesEvent event) {
        com.brandon3055.brandonscore.capability.CapabilityOP.registerBlockEntity(event, DEContent.TILE_STORAGE_CORE.get());
    }

    @Override
    public void tick() {
        super.tick();
        if (!level.isClientSide()) {
            if (activeBuilder != null) {
                if (activeBuilder.isDead()) {
                    activeBuilder = null;
                } else {
                    activeBuilder.updateProcess();
                }
            }

            if (tier.get() == 8) {
                fillPercent.set(0F);
            } else {
                fillPercent.set(((float) energy.getOPStored() / (float) energy.getMaxOPStored()));
            }
            sampleRateHistory();
            sampleMinuteHistory();
            if (++beamTick >= 10) {
                beamTick = 0;
                beamForceField();
            }
        }
    }

    // ### Beam force field (eli.8, Extras switch beamForceField): every half second, living entities inside a stabilizer
    // beam are pushed out sideways and take beamDamage. Creative/spectator players are never affected; items are ignored.
    private int beamTick;

    private void beamForceField() {
        if (!active.get() || !stabilizersValid.get() || !DEConfig.extra("beamForceField")) return;
        double half = tier.get() >= ADV_STABILIZER_TIER ? 1.2 : 0.4; // advanced (3x3) stabilizers have a thicker beam
        net.minecraft.world.phys.Vec3 core = net.minecraft.world.phys.Vec3.atCenterOf(worldPosition);
        for (ManagedPos offset : stabilizerPositions) {
            BlockPos off = offset.get();
            if (off == null) continue;
            net.minecraft.world.phys.Vec3 stab = net.minecraft.world.phys.Vec3.atCenterOf(worldPosition.subtract(off));
            Direction.Axis axis = Direction.getNearest(off, Direction.NORTH).getAxis();
            net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(stab, core)
                    .inflate(axis == Direction.Axis.X ? 0 : half, axis == Direction.Axis.Y ? 0 : half, axis == Direction.Axis.Z ? 0 : half);
            for (net.minecraft.world.entity.LivingEntity e : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, box)) {
                if (e instanceof Player p) {
                    if (!DEConfig.beamAffectsPlayers || p.isCreative() || p.isSpectator()) continue;
                } else if (!DEConfig.beamAffectsMobs) continue;
                if (DEConfig.beamPush) {
                    // Away from the beam's centre line, on the two axes across the beam.
                    double dx = axis == Direction.Axis.X ? 0 : e.getX() - core.x;
                    double dy = axis == Direction.Axis.Y ? 0 : e.getY() + e.getBbHeight() / 2 - core.y;
                    double dz = axis == Direction.Axis.Z ? 0 : e.getZ() - core.z;
                    double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (len < 1.0E-3) { dx = axis == Direction.Axis.X ? 0 : 1; dz = axis == Direction.Axis.Z ? 0 : 1; len = Math.sqrt(dx * dx + dz * dz); }
                    e.push(dx / len * 0.6, Math.max(0.15, dy / len * 0.6), dz / len * 0.6);
                    e.hurtMarked = true; // sends the new velocity to players
                }
                if (DEConfig.beamDamage > 0 && level instanceof net.minecraft.server.level.ServerLevel sl) {
                    e.hurtServer(sl, com.brandon3055.draconicevolution.init.DEDamage.coreBeam(level), (float) DEConfig.beamDamage);
                }
            }
        }
    }

    // ### Rate history (eli.8): average net OP/t per 5 s sample, last 5 minutes. Not saved; sent to players with the screen open.
    public static final int HISTORY_SAMPLES = 60, HISTORY_TICKS = 100;
    private final long[] rateHistory = new long[HISTORY_SAMPLES];
    private int historyCount, historyTick;
    private long historySum;
    /** Client copy, oldest first. */
    public long[] clientRateHistory = new long[0];

    // ### Minute history (eli.8 Core Monitor stats): one sample per minute for 24 h. Not saved (starts over when the
    // core's chunk reloads or the server restarts). ponytail: in memory only; save it if players want stats across restarts.
    public static final int MINUTE_SAMPLES = 1440, MINUTE_TICKS = 1200;
    public final long[] minuteNet = new long[MINUTE_SAMPLES], minutePeakIn = new long[MINUTE_SAMPLES], minutePeakOut = new long[MINUTE_SAMPLES];
    public final float[] minuteLowFill = new float[MINUTE_SAMPLES];
    public int minuteCount;
    private int minuteTick;
    private long minuteSum, minuteMaxIn, minuteMaxOut;
    private float minuteMinFill = 2;

    private void sampleMinuteHistory() {
        if (!DEConfig.extra("coreMonitor")) return;
        var io = energy.getIOInfo();
        if (io != null) {
            minuteSum = saturatedAdd(minuteSum, saturatedSub(io.currentInput(), io.currentOutput()));
            minuteMaxIn = Math.max(minuteMaxIn, io.currentInput());
            minuteMaxOut = Math.max(minuteMaxOut, io.currentOutput());
        }
        if (!energy.isUnlimited()) minuteMinFill = Math.min(minuteMinFill, fillPercent.get());
        if (++minuteTick < MINUTE_TICKS) return;
        shift(minuteNet, minuteSum / MINUTE_TICKS);
        shift(minutePeakIn, minuteMaxIn);
        shift(minutePeakOut, minuteMaxOut);
        System.arraycopy(minuteLowFill, 1, minuteLowFill, 0, MINUTE_SAMPLES - 1);
        minuteLowFill[MINUTE_SAMPLES - 1] = minuteMinFill > 1 ? -1 : minuteMinFill;
        minuteCount = Math.min(minuteCount + 1, MINUTE_SAMPLES);
        minuteTick = 0;
        minuteSum = minuteMaxIn = minuteMaxOut = 0;
        minuteMinFill = 2;
    }

    /** a + b, held at Long.MIN_VALUE..Long.MAX_VALUE instead of wrapping (unlimited cores can report rates near the long limit, #651). */
    public static long saturatedAdd(long a, long b) {
        long r = a + b;
        // Overflow only when a and b have the same sign and r has the other sign.
        if (((a ^ r) & (b ^ r)) < 0) return a < 0 ? Long.MIN_VALUE : Long.MAX_VALUE;
        return r;
    }

    /** a - b, held at Long.MIN_VALUE..Long.MAX_VALUE instead of wrapping. */
    public static long saturatedSub(long a, long b) {
        long r = a - b;
        // Overflow only when a and b have different signs and r's sign differs from a's.
        if (((a ^ b) & (a ^ r)) < 0) return a < 0 ? Long.MIN_VALUE : Long.MAX_VALUE;
        return r;
    }

    private static void shift(long[] a, long v) {
        System.arraycopy(a, 1, a, 0, a.length - 1);
        a[a.length - 1] = v;
    }

    /** Last 5 minutes of 5 s samples (empty if the rate history switch is off), oldest first. */
    public long[] recentHistory() {
        long[] h = new long[historyCount];
        System.arraycopy(rateHistory, HISTORY_SAMPLES - historyCount, h, 0, historyCount);
        return h;
    }

    private void sampleRateHistory() {
        if (!com.brandon3055.draconicevolution.DEConfig.extra("coreRateHistory")) return;
        var io = energy.getIOInfo();
        if (io != null) historySum = saturatedAdd(historySum, saturatedSub(io.currentInput(), io.currentOutput()));
        if (++historyTick < HISTORY_TICKS) return;
        System.arraycopy(rateHistory, 1, rateHistory, 0, HISTORY_SAMPLES - 1);
        rateHistory[HISTORY_SAMPLES - 1] = historySum / HISTORY_TICKS;
        historyCount = Math.min(historyCount + 1, HISTORY_SAMPLES);
        historySum = 0;
        historyTick = 0;
        for (Player player : getAccessingPlayers()) {
            if (player instanceof ServerPlayer sp) sendRateHistory(sp);
        }
    }

    private void sendRateHistory(ServerPlayer player) {
        sendPacketToClient(player, out -> {
            out.writeVarInt(historyCount);
            for (int i = HISTORY_SAMPLES - historyCount; i < HISTORY_SAMPLES; i++) out.writeLong(rateHistory[i]);
        }, MSG_RATE_HISTORY);
    }

    @Override
    public void onPlayerOpenContainer(Player player) {
        super.onPlayerOpenContainer(player);
        if (player instanceof ServerPlayer sp) sendRateHistory(sp);
    }

    @Override
    public void receivePacketFromServer(MCDataInput data, int id) {
        if (id == MSG_RATE_HISTORY) {
            long[] h = new long[data.readVarInt()];
            for (int i = 0; i < h.length; i++) h[i] = data.readLong();
            clientRateHistory = h;
        } else {
            super.receivePacketFromServer(data, id);
        }
    }

    // ### Interaction

    @Override
    public InteractionResult handleRemoteClick(Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer) {
            validateStructure();
            player.openMenu(this, worldPosition);
            return InteractionResult.SUCCESS;
        }

        return InteractionResult.SUCCESS;
    }

    @Override
    public void receivePacketFromClient(MCDataInput data, ServerPlayer client, int id) {
        super.receivePacketFromClient(data, client, id);
        switch (id) {
            case MSG_TOGGLE_ACTIVATION -> toggleActivation();
            case MSG_BUILD_CORE -> attemptAutoBuild(client);
        }
    }

    @Override
    public InteractionResult onBlockUse(BlockState state, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        return handleRemoteClick(player, hit);
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int currentWindowIndex, Inventory playerInventory, Player player) {
        return new EnergyCoreMenu(currentWindowIndex, player.getInventory(), this);
    }

    @Override
    public int getAccessDistanceSq() {
        return 1024;
    }


    // ### Form/Revert Multi-block

    public void toggleActivation() {
        if (!level.isClientSide()) {
            if (active.get()) {
                deactivateCore();
                return;
            } else if (!validateStructure()) {
                return;
            }

            MultiBlockDefinition definition = getMultiBlockDef();
            if (definition == null) {
                return;
            }

            for (Map.Entry<BlockPos, MultiBlockPart> entry : definition.getBlocksAt(worldPosition).entrySet()) {
                BlockPos pos = entry.getKey();
                MultiBlockPart part = entry.getValue();
                if (pos.equals(worldPosition) || level.isEmptyBlock(pos) || part instanceof EmptyPart) {
                    continue;
                }

                BlockState originalState = level.getBlockState(pos);
                //Fixes edge case where core can deactivate without reverting structure blocks,
                //Only ever happened once due to a crash that is now fixed, but just to be safe...
                if (originalState.is(DEContent.STRUCTURE_BLOCK.get())) {
                    deactivateCore();
                    LOGGER.error("Detected existing structure block when attempting to activate core...");
                    return;
                }
                level.setBlockAndUpdate(pos, DEContent.STRUCTURE_BLOCK.get().defaultBlockState());
                BlockEntity tile = level.getBlockEntity(pos);
                if (tile instanceof TileStructureBlock) {
                    ((TileStructureBlock) tile).blockName.set(BuiltInRegistries.BLOCK.getKey(originalState.getBlock()));
                    ((TileStructureBlock) tile).setController(this);
                }
            }

            buildGuide.set(false);
            active.set(true);
            updateStabilizers(true);
            energy.validateStorage();
            if (level.getBlockState(worldPosition).hasProperty(EnergyCore.ACTIVE)) level.setBlockAndUpdate(worldPosition, level.getBlockState(worldPosition).setValue(EnergyCore.ACTIVE, true));
            linkUUID.set(UUID.randomUUID());
        }
    }

    /**
     * Sets the "isCoreActive" value in each of the stabilizers
     */
    private void updateStabilizers(boolean coreActive) {
        for (ManagedPos offset : stabilizerPositions) {
            if (offset.get() == null) continue;
            BlockPos tilePos = worldPosition.offset(-offset.get().getX(), -offset.get().getY(), -offset.get().getZ());
            BlockEntity tile = level.getBlockEntity(tilePos);

            if (tile instanceof TileEnergyCoreStabilizer stabilizer) {
                stabilizer.isCoreActive.set(coreActive);
            }
        }
    }

    public void deactivateCore() {
        if (level.isClientSide()) {
            return;
        }
        linkUUID.set(null);
        if (level.getBlockState(worldPosition).hasProperty(EnergyCore.ACTIVE)) level.setBlockAndUpdate(worldPosition, level.getBlockState(worldPosition).setValue(EnergyCore.ACTIVE, false));
        MultiBlockDefinition definition = getMultiBlockDef();
        if (definition == null) {
            return;
        }

        definition.getBlocksAt(worldPosition).keySet().forEach(pos -> {
            BlockEntity tile = level.getBlockEntity(pos);
            if (tile instanceof TileStructureBlock) {
                ((TileStructureBlock) tile).revert();
            }
        });

        active.set(false);
        updateStabilizers(false);
    }

    /**
     * Frees any stabilizers that are still linked to the core and clears the offset list
     */
    private void releaseStabilizers() {
        for (ManagedPos offset : stabilizerPositions) {
            if (offset.get() == null) continue;
            BlockPos tilePos = worldPosition.offset(-offset.get().getX(), -offset.get().getY(), -offset.get().getZ());
            BlockEntity tile = level.getBlockEntity(tilePos);

            if (tile instanceof TileEnergyCoreStabilizer stabilizer) {
                stabilizer.setCore(null);
            }

            offset.set(null);
        }
    }

    public void onRemoved() {
        releaseStabilizers();
    }

    // ### Validate Multi-block

    /**
     * This method will check if the structure is valid.
     * If the structure has already been validated this method will check that it is still valid.
     */
    @Override
    public boolean validateStructure() {
        if (level == null || level.isClientSide()) return true;
        coreValid.set(isCoreValidForTier(tier.get()));
        checkStabilizers();
        boolean structureValid = isStructureValid();

        if (!structureValid && active.get()) {
            active.set(false);
            deactivateCore();
        }

        return structureValid;
    }

    @Override
    public boolean isStructureValid() {
        return stabilizersValid.get() && coreValid.get();
    }

    private boolean isCoreValidForTier(int tier) {
        MultiBlockDefinition definition = getMultiBlockDef();
        if (definition == null) {
            DraconicEvolution.LOGGER.error("Unable to find multi block definition for tier " + tier + " energy core. Something is broken...");
            return false;
        }

        List<InvalidPart> invalidParts = definition.test(level, worldPosition);
        //TODO Maybe let the player know which parts are invalid?
        return invalidParts.isEmpty();
    }

    /**
     * If stabilizersOK is true this method will check to make sure the stabilisers are still valid.
     * Otherwise, it will check for a valid stabiliser configuration.
     */
    public boolean checkStabilizers() {
        boolean valid = true;
        //Check existing stabilizers are still valid.
        if (stabilizersValid.get()) {
            for (ManagedPos offset : stabilizerPositions) {
                if (offset.get() == null) {
                    valid = false;
                } else {
                    BlockPos tilePos = worldPosition.subtract(offset.get());
                    BlockEntity tile = level.getBlockEntity(tilePos);
                    if (tile instanceof TileEnergyCoreStabilizer stabilizer) {
                        if (stabilizer.getCore() != this || (reqAdvStabilizers() && !stabilizer.isStructureValid())) {
                            valid = false;
                        }
                    } else {
                        valid = false;
                    }
                }
                if (!valid) {
                    break;
                }
            }

            if (!valid) {
                stabilizersValid.set(false);
                releaseStabilizers();
            }
            //Otherwise look for available valid stabilizers.
        } else {
            //For each axis
            for (Direction.Axis axis : Direction.Axis.VALUES) {
                Direction[] dirs = FacingUtils.getFacingsAroundAxis(axis);
                List<TileEnergyCoreStabilizer> found = new ArrayList<>();

                //For each of the 4 possible directions around the axis
                for (int fIndex = 0; fIndex < dirs.length; fIndex++) {
                    Direction facing = dirs[fIndex];
                    for (int dist = 1; dist < MAX_STABILIZER_DIST; dist++) {
                        BlockPos testPos = worldPosition.offset(facing.getStepX() * dist, facing.getStepY() * dist, facing.getStepZ() * dist);
                        BlockEntity tile = level.getBlockEntity(testPos);
                        if (!(tile instanceof TileEnergyCoreStabilizer stabilizer)) {
                            continue;
                        }
                        TileEnergyCore currentCore = stabilizer.getCore();
                        if ((currentCore == null || stabilizer.getCore() == this) && stabilizer.isSuitableForCore(tier.get(), this)) {
                            found.add(stabilizer);
                            break;
                        }
                    }
                }

                if (found.size() == 4) {
                    for (TileEnergyCoreStabilizer stab : found) {
                        stabilizerPositions[found.indexOf(stab)].set(new BlockPos(worldPosition.getX() - stab.getBlockPos().getX(), worldPosition.getY() - stab.getBlockPos().getY(), worldPosition.getZ() - stab.getBlockPos().getZ()));
                        stab.setCore(this);
                    }
                    stabilizersValid.set(true);
                    break;
                }
            }

            if (!stabilizersValid.get()) {
                valid = false;
            }
        }
        return valid;
    }

    public boolean reqAdvStabilizers() {
        return tier.get() >= ADV_STABILIZER_TIER;
    }

    // ### Energy handling ###

    private long getCapacity() {
        if (tier.get() <= 0 || tier.get() > 8) {
            DraconicEvolution.LOGGER.error("Tier not valid! WTF!!!");
            return 0;
        }
        return DEConfig.coreCapacity[tier.get() - 1];
    }

    // MultiBlock

    @Nullable
    public MultiBlockDefinition getMultiBlockDef() {
        if (definitionCache == null || defCacheLastTier != tier.get()) {
            defCacheLastTier = tier.get();
            definitionCache = MultiBlockManager.getDefinition(Identifier.fromNamespaceAndPath(DraconicEvolution.MODID, "energy_core_" + tier.get()));
        }
        return definitionCache;
    }

    private void attemptAutoBuild(ServerPlayer player) {
        if (activeBuilder != null && !activeBuilder.isDead()) {
            player.sendSystemMessage(Component.translatable("msg.draconicevolution.energy_core.already_building").withStyle(ChatFormatting.RED));
        } else {
            MultiBlockDefinition definition = getMultiBlockDef();
            if (definition != null) {
                activeBuilder = new MultiBlockBuilder(level, getBlockPos(), definition, player, this);
            }
        }
    }

    // ### Rendering

    public int getColour() {
        if (tier.get() == 8) {
            return Colour.packRGBA(1F, 0.28F, 0.05F, 1F);
        }

        float colour = 1F - fillPercent.get();
        return Colour.packRGBA(1F, colour * 0.3f, colour * 0.7f, 1F);
    }

    @Override
    public boolean renderSelectionBox(ExtractBlockOutlineRenderStateEvent event) {
        return false;
    }

    //    VoxelShape shape = null;
//    VoxelShape shape2 = null;
    @Override
    public VoxelShape getShapeForPart(BlockPos pos, CollisionContext context) {
        //Todo efficiently generate a shape that represents the entire core.
//        Vector3 offset = Vector3.fromBlockPosCenter(worldPosition);
//        offset.subtract(pos);
//
//        if (shape2 == null || shape == null) {
//            double resolution = 1;//0.25;
//            double hr = resolution / 2;
//            double rad = 3.75;//Math.round((RenderTileEnergyCore.SCALES[tier.get() - 1] / 2) / resolution) * resolution;
//
//            shape = Shapes.empty();
//            List<VoxelShape> shapes = new ArrayList<>();
//
//            for (double x = -rad; x < rad; x += resolution) {
//                for (double y = -rad; y < rad; y += resolution) {
//                    for (double z = -rad; z < rad; z += resolution) {
//                        if (MathUtils.distanceSq(new Vector3(0, 0, 0), new Vector3(x, y, z)) <= rad * rad) {
//                            shapes.add(Shapes.box(x - hr, y - hr, z - hr, x + hr, y + hr, z + hr));
//                        }
//                    }
//                }
//            }
//
//            shape = Shapes.or(shape, shapes.toArray(new VoxelShape[0]));
//        }
//
//        shape2 = shape;
//        return shape.move(offset.x, offset.y, offset.z);
        return Shapes.block();
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        onRemoved();
    }
}

