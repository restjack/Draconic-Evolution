package com.brandon3055.draconicevolution.network;

import codechicken.lib.data.MCDataInputStream;
import codechicken.lib.data.MCDataOutputStream;
import com.brandon3055.draconicevolution.network.CrystalUpdateBatcher.BatchedCrystalUpdate;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import static com.brandon3055.draconicevolution.network.CrystalUpdateBatcher.BatchedCrystalUpdate.RECEIVER_OFFSET;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Energy crystal beam updates: a Chaotic wireless crystal can need 32 links + 128 receivers = 160 entries,
 * which the old signed-byte count and indices could not carry.
 */
public class CrystalUpdateBatchTest {

    private static BatchedCrystalUpdate roundTrip(BatchedCrystalUpdate update) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        update.writeData(new MCDataOutputStream(bytes));
        MCDataInputStream in = new MCDataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        BatchedCrystalUpdate read = new BatchedCrystalUpdate();
        read.readData(in);
        return read;
    }

    private static BatchedCrystalUpdate update(int links, int receivers) {
        BatchedCrystalUpdate update = new BatchedCrystalUpdate(-123456, 9_876_543_210L);
        for (int i = 0; i < links; i++) {
            update.indexToFlowMap.put(i, (byte) (i * 7));
        }
        for (int i = 0; i < receivers; i++) {
            update.indexToFlowMap.put(RECEIVER_OFFSET + i, (byte) (255 - i));
        }
        return update;
    }

    @Test
    public void chaoticCrystal160EntriesRoundTrip() {
        BatchedCrystalUpdate sent = update(32, 128);
        assertEquals(160, sent.indexToFlowMap.size());
        BatchedCrystalUpdate read = roundTrip(sent);
        assertEquals(sent.crystalID, read.crystalID);
        assertEquals(sent.crystalCapacity, read.crystalCapacity);
        assertEquals(sent.indexToFlowMap, read.indexToFlowMap);
        // Receiver 127 used to land on (byte) 255 = -1 and the count on (byte) 160 = -96.
        assertEquals((byte) (255 - 127), read.indexToFlowMap.get(RECEIVER_OFFSET + 127));
    }

    @Test
    public void threeHundredEntriesRoundTrip() {
        BatchedCrystalUpdate sent = update(100, 200);
        assertEquals(300, sent.indexToFlowMap.size());
        BatchedCrystalUpdate read = roundTrip(sent);
        assertEquals(sent.indexToFlowMap, read.indexToFlowMap);
        assertEquals(new ArrayList<>(sent.indexToFlowMap.keySet()), new ArrayList<>(read.indexToFlowMap.keySet()));
    }

    @Test
    public void emptyUpdateRoundTrips() {
        BatchedCrystalUpdate read = roundTrip(update(0, 0));
        assertEquals(0, read.indexToFlowMap.size());
        assertEquals(9_876_543_210L, read.crystalCapacity);
    }

    @Test
    public void mergeKeepsIndexOrderOnPartialUpdates() {
        List<Byte> links = new LinkedList<>(List.of((byte) 1, (byte) 2, (byte) 3, (byte) 4));
        List<Byte> receivers = new LinkedList<>(List.of((byte) 10, (byte) 20, (byte) 30));

        // Changed entries arrive in any order; the old LinkedHashMap rebuild put them first.
        Map<Integer, Byte> flows = new LinkedHashMap<>();
        flows.put(3, (byte) 44);
        flows.put(RECEIVER_OFFSET + 2, (byte) 33);
        flows.put(1, (byte) 22);

        assertEquals(List.of((byte) 1, (byte) 22, (byte) 3, (byte) 44), BatchedCrystalUpdate.mergeFlows(links, flows, 0));
        assertEquals(List.of((byte) 10, (byte) 20, (byte) 33), BatchedCrystalUpdate.mergeFlows(receivers, flows, RECEIVER_OFFSET));
    }

    @Test
    public void mergeGrowsForNewSlots() {
        Map<Integer, Byte> flows = new LinkedHashMap<>();
        flows.put(RECEIVER_OFFSET + 129, (byte) 9);
        List<Byte> receivers = BatchedCrystalUpdate.mergeFlows(new ArrayList<>(List.of((byte) 5)), flows, RECEIVER_OFFSET);
        assertEquals(130, receivers.size());
        assertEquals((byte) 5, receivers.get(0));
        assertEquals((byte) 0, receivers.get(64));
        assertEquals((byte) 9, receivers.get(129));
        // Receiver keys never leak into the link list.
        assertEquals(List.of(), BatchedCrystalUpdate.mergeFlows(List.of(), flows, 0));
    }
}
