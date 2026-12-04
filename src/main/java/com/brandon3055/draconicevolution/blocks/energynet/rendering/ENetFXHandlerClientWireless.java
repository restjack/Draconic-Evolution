package com.brandon3055.draconicevolution.blocks.energynet.rendering;

import com.brandon3055.draconicevolution.client.DEParticleEffects;
import com.brandon3055.brandonscore.lib.Vec3D;
import com.brandon3055.draconicevolution.api.energy.ICrystalLink;
import com.brandon3055.draconicevolution.blocks.energynet.tileentity.TileCrystalWirelessIO;
import com.brandon3055.draconicevolution.client.DEParticles;
import com.brandon3055.draconicevolution.client.handler.ClientEventHandler;
import com.brandon3055.draconicevolution.client.render.effect.CrystalFXBase;
import com.brandon3055.draconicevolution.client.render.effect.CrystalFXBeam;
import com.brandon3055.draconicevolution.client.render.effect.CrystalFXLink;
import com.brandon3055.draconicevolution.client.render.effect.CrystalFXWireless;
import com.brandon3055.draconicevolution.network.CrystalUpdateBatcher.BatchedCrystalUpdate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.LinkedList;
import java.util.List;
import java.util.Map;

/**
 * Created by brandon3055 on 29/11/2016.
 */
public class ENetFXHandlerClientWireless extends ENetFXHandler<TileCrystalWirelessIO> {

    protected CrystalFXBase staticFX;
    protected LinkedList<CrystalFXBase> beamFXList = new LinkedList<>();
    protected LinkedList<CrystalFXBase> transferFXList = new LinkedList<>();
    protected LinkedList<CrystalFXBase> linkFX = null;

    public ENetFXHandlerClientWireless(TileCrystalWirelessIO tile) {
        super(tile);
    }

    @Override
    public void update() {
        //region Update Static FX
        if (tile.hasStaticFX()) {
            if (staticFX == null || !staticFX.isAlive()) {
                staticFX = tile.createStaticFX();
                DEParticleEffects.addParticleDirect(tile.getLevel(), staticFX);
            }
            staticFX.updateFX(0.5F);
        }
        //endregion

        //region Update Beams
        boolean requiresUpdate = false;

        for (CrystalFXBase beam : beamFXList) {
            if (!beam.isAlive()) {
                requiresUpdate = true;
            }

            int i = beamFXList.indexOf(beam);
            if (tile.flowRates.size() > i && i >= 0) {
                beam.updateFX((tile.flowRates.get(i) & 0xFF) / 255F);
            }
        }

        //endregion

        //region Update ReceiverFX
        for (CrystalFXBase transFX : transferFXList) {
            if (!transFX.isAlive()) {
                requiresUpdate = true;
            }

            int i = transferFXList.indexOf(transFX);
            if (tile.receiverFlowRates.size() > i && i >= 0) {
                transFX.updateFX((tile.receiverFlowRates.get(i) & 0xFF) / 255F);
            }
        }

        if (requiresUpdate || tile.getReceivers().size() != transferFXList.size() || tile.getLinks().size() != beamFXList.size()) {
            reloadConnections();//TODO Make This Better. If needed...
        }
        //endregion

        if (ClientEventHandler.playerHoldingWrench) {
            if (linkFX == null || linkFX.size() != tile.getReceivers().size()) {
                if (linkFX != null) {
                    for (CrystalFXBase fx : linkFX) {
                        fx.remove();
                    }
                }

                linkFX = new LinkedList<>();
                for (BlockPos receiver : tile.getReceivers()) {
                    CrystalFXLink link = new CrystalFXLink((ClientLevel)tile.getLevel(), tile, Vec3D.getCenter(receiver));
                    linkFX.add(link);
                    DEParticleEffects.addParticleDirect(tile.getLevel(), link);
                }
            }
        } else if (linkFX != null) {
            linkFX = null;
        }
    }

    @Override
    public void updateReceived(BatchedCrystalUpdate update) {
        tile.modifyEnergyStored(update.crystalCapacity - tile.getEnergyStored());
        Map<Integer, Byte> flowMap = update.indexToFlowMap;
        List<Byte> links = BatchedCrystalUpdate.mergeFlows(tile.flowRates, flowMap, 0);
        List<Byte> receivers = BatchedCrystalUpdate.mergeFlows(tile.receiverFlowRates, flowMap, BatchedCrystalUpdate.RECEIVER_OFFSET);

        tile.flowRates.clear();
        tile.flowRates.addAll(links);
        tile.receiverFlowRates.clear();
        tile.receiverFlowRates.addAll(receivers);
    }

    @Override
    public void reloadConnections() {
        beamFXList.clear();
        transferFXList.clear();

        for (BlockPos pos : tile.getLinks()) {
            BlockEntity target = tile.getLevel().getBlockEntity(pos);
            if (!(target instanceof ICrystalLink)) {
                continue;
            }
            CrystalFXBeam beam = new CrystalFXBeam(tile.getLevel(), tile, (ICrystalLink) target);
            beamFXList.add(beam);
            DEParticleEffects.addParticleDirect(tile.getLevel(), beam);
        }

        for (BlockPos pos : tile.getReceivers()) {
            CrystalFXWireless wirelessFX = new CrystalFXWireless((ClientLevel)tile.getLevel(), tile, pos);
            transferFXList.add(wirelessFX);
            DEParticleEffects.addParticleDirect(tile.getLevel(), wirelessFX);
        }
    }

    @Override
    public void tileUnload() {
        super.tileUnload();
    }
}
