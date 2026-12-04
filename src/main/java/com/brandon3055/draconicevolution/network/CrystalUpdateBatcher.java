package com.brandon3055.draconicevolution.network;

import codechicken.lib.data.MCDataInput;
import codechicken.lib.data.MCDataOutput;
import codechicken.lib.packet.PacketCustom;
import com.brandon3055.brandonscore.BrandonsCore;
import com.brandon3055.draconicevolution.blocks.energynet.tileentity.TileCrystalBase;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.*;


/**
 * Created by brandon3055 on 29/11/2016.
 * Update batcher for the Energy Net Beam effects.
 */
public class CrystalUpdateBatcher {

    public static final Map<Integer, BlockPos> ID_CRYSTAL_MAP = new HashMap<>();
    private static final Map<ServerPlayer, List<BatchedCrystalUpdate>> batchQue = new HashMap<>();

    public CrystalUpdateBatcher() {}

    public static void queData(BatchedCrystalUpdate update, ServerPlayer target) {
        batchQue.computeIfAbsent(target, e -> new ArrayList<>()).add(update);
    }

    public static void tickEnd() {
        if (!batchQue.isEmpty()) {
            for (ServerPlayer playerMP : batchQue.keySet()) {
                List<BatchedCrystalUpdate> playerData = batchQue.get(playerMP);
                if (!playerData.isEmpty()) {
                    PacketCustom packet = new PacketCustom(DraconicNetwork.CHANNEL_NAME, DraconicNetwork.C_CRYSTAL_UPDATE, playerMP.registryAccess());
                    packet.writeVarInt(playerData.size());
                    playerData.forEach(update -> update.writeData(packet));
                    packet.sendToPlayer(playerMP);
                }
            }
            batchQue.clear();
        }
    }

    public static void handleBatchedData(MCDataInput input) {
        int count = input.readVarInt();
        for (int i = 0; i < count; i++) {
            BatchedCrystalUpdate update = new BatchedCrystalUpdate();
            update.readData(input);
            if (!ID_CRYSTAL_MAP.containsKey(update.crystalID)) {
                continue;
            }

            BlockEntity tile = BrandonsCore.proxy.getClientWorld().getBlockEntity(ID_CRYSTAL_MAP.get(update.crystalID));
            if (tile instanceof TileCrystalBase && !tile.isRemoved()) {
                ((TileCrystalBase) tile).receiveBatchedUpdate(update);
            }
        }

    }

    public static class BatchedCrystalUpdate {
        /**
         * Wireless receiver flows are sent at {@code RECEIVER_OFFSET + i}. It sits above any link maximum,
         * so link and receiver indices never overlap.
         */
        public static final int RECEIVER_OFFSET = 1024;

        public int crystalID;
        public long crystalCapacity;
        public Map<Integer, Byte> indexToFlowMap = new LinkedHashMap<>();

        public BatchedCrystalUpdate() {}

        public BatchedCrystalUpdate(int crystalID, long crystalCapacity) {
            this.crystalID = crystalID;
            this.crystalCapacity = crystalCapacity;
        }

        public void writeData(MCDataOutput output) {
            output.writeVarInt(crystalID);
            output.writeVarLong(crystalCapacity);
            output.writeVarInt(indexToFlowMap.size());
            for (Map.Entry<Integer, Byte> entry : indexToFlowMap.entrySet()) {
                output.writeVarInt(entry.getKey());
                output.writeByte(entry.getValue());
            }
        }

        public void readData(MCDataInput input) {
            crystalID = input.readVarInt();
            crystalCapacity = input.readVarLong();
            int count = input.readVarInt();
            for (int i = 0; i < count; i++) {
                int index = input.readVarInt();
                indexToFlowMap.put(index, input.readByte());
            }
        }

        /**
         * Rebuilds a flow list by index: entry {@code i} takes {@code flowMap[offset + i]} when the update has it,
         * otherwise the old value (0 for a new slot). The list grows to fit the highest index in the update,
         * up to {@link #RECEIVER_OFFSET} entries.
         */
        public static List<Byte> mergeFlows(List<Byte> old, Map<Integer, Byte> flowMap, int offset) {
            List<Byte> base = old instanceof RandomAccess ? old : new ArrayList<>(old);
            int size = base.size();
            for (int key : flowMap.keySet()) {
                int i = key - offset;
                if (i >= 0 && i < RECEIVER_OFFSET && i + 1 > size) {
                    size = i + 1;
                }
            }
            List<Byte> merged = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                Byte flow = flowMap.get(offset + i);
                if (flow == null) {
                    flow = i < base.size() ? base.get(i) : (byte) 0;
                }
                merged.add(flow);
            }
            return merged;
        }
    }
}
