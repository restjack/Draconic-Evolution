package com.brandon3055.draconicevolution.client.render.effect;

import com.brandon3055.draconicevolution.blocks.energynet.EnergyCrystal;

import com.brandon3055.draconicevolution.blocks.energynet.tileentity.TileCrystalBase;

import com.brandon3055.draconicevolution.client.AtlasTextureHelper;

import com.brandon3055.draconicevolution.client.handler.ClientEventHandler;

import com.mojang.blaze3d.opengl.GlStateManager;

import com.mojang.blaze3d.systems.RenderSystem;

import com.mojang.blaze3d.vertex.*;

import net.minecraft.client.Camera;

import net.minecraft.client.Minecraft;

import net.minecraft.client.multiplayer.ClientLevel;

import net.minecraft.client.particle.ParticleRenderType;

import net.minecraft.client.renderer.GameRenderer;

import net.minecraft.client.renderer.texture.TextureAtlas;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import net.minecraft.client.renderer.texture.TextureManager;

import net.minecraft.world.phys.Vec3;

import org.joml.Vector3f;



/**
 * Created by brandon3055 on 29/11/2016.
 */
public class CrystalFXRing extends CrystalFXBase<TileCrystalBase> {

    private long rSeed = 0;

    public CrystalFXRing(ClientLevel worldIn, TileCrystalBase tile) {
        super(worldIn, tile);
        this.age = worldIn.getRandom().nextInt(1024);
        this.rSeed = tile.getBlockPos().asLong();
    }

    @Override
    public void tick() {
        super.tick();
        if (ticksTillDeath-- <= 0) {
            remove();
        }

        float[] r = {0.0F, 0.8F, 1.0F, 1.0F};
        float[] g = {0.8F, 0.1F, 0.7F, 0.12F};
        float[] b = {1F, 1F, 0.2F, 0.12F};

        rCol = r[tile.getTier()];
        gCol = g[tile.getTier()];
        bCol = b[tile.getTier()];
    }

    @Override
    public net.minecraft.resources.Identifier texture() {
        return net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_PARTICLES;
    }

    /**
     * DA #518: the ring's random values (rFloat3, rFloat4, direction and the two sub-orbit jitters per particle). The
     * old render re-seeded the random with the block position every frame and drew them again, so they never change:
     * drawn once here, for the most particles a ring shows, in the same order.
     */
    private static final int MAX_PARTICLES = 100;
    private float[] randoms;

    private float[] randoms() {
        if (randoms == null) {
            random.setSeed(rSeed);
            float[] out = new float[MAX_PARTICLES * 5];
            for (int i = 0; i < MAX_PARTICLES; i++) {
                out[i * 5] = random.nextFloat();
                out[i * 5 + 1] = random.nextFloat();
                out[i * 5 + 2] = random.nextBoolean() ? 1 : -1;
                out[i * 5 + 3] = random.nextFloat();
                out[i * 5 + 4] = random.nextFloat();
            }
            randoms = out;
        }
        return randoms;
    }

    /**
     * Particles in a ring: 20 to 100 by distance as before (all 100 within about 4 blocks, 20 from about 25 blocks),
     * and DA #518: from 32 blocks fewer again, down to 8 at 96 blocks and beyond (they are a few pixels there).
     */
    static double particleCount(double distSq) {
        double mipLevel = Math.max(0, Math.min(1, (distSq - 20) / 600D));
        double count = 20 + (80 * (1 - mipLevel));
        if (distSq > 32 * 32) {
            double far = Math.min(1, (Math.sqrt(distSq) - 32) / 64D);
            count *= 1 - 0.6 * far;
        }
        return count;
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTicks) {
        if (!renderEnabled || AtlasTextureHelper.ENERGY_PARTICLE == null || AtlasTextureHelper.ENERGY_PARTICLE[0] == null) {
            return;
        }

        boolean wierless = tile.getCrystalType() == EnergyCrystal.CrystalType.WIRELESS;

        float[] rand = randoms();
        float animTime = ClientEventHandler.elapsedTicks + age + partialTicks;
        float[] corners = corners(camera);

        Vec3 view = camera.position();
        float viewX = (float) (this.x - view.x());
        float viewY = (float) (this.y - view.y());
        float viewZ = (float) (this.z - view.z());
        double distSq = camera.blockPosition().distToCenterSqr(x, y, z);
        double mipLevel = Math.max(0, Math.min(1, (distSq - 20) / 600D));

        int texIndex = (ClientEventHandler.elapsedTicks) % AtlasTextureHelper.ENERGY_PARTICLE.length;
        TextureAtlasSprite sprite = AtlasTextureHelper.ENERGY_PARTICLE[texIndex];
        float eMinU = sprite.getU0(), eMaxU = sprite.getU1(), eMinV = sprite.getV0(), eMaxV = sprite.getV1();
        TextureAtlasSprite orb = AtlasTextureHelper.ORB_PARTICLE;
        float oMinU = orb.getU0(), oMaxU = orb.getU1(), oMinV = orb.getV0(), oMaxV = orb.getV1();
        float ir = wierless ? 1 : 0;
        float ig = wierless ? 0 : 1;
        float ib = wierless ? 0 : 1;

        double pCount = particleCount(distSq);
        for (int i = 0; i < pCount && i < MAX_PARTICLES; i++) {
            double rotation = i / pCount * (3.141 * 2D) + animTime / 80D;

            float rFloat3 = rand[i * 5];
            float rFloat4 = rand[i * 5 + 1];

            //region Shadow
            float scale = 0.01F + (rFloat4 * 0.05F) + ((float) mipLevel * 0.2F);
            rotation -= 0.05F;
            //endregion

            //region Sub Circular Calculation
            double subRotationRadius = (0.1 * rFloat3) + 0.02;
            double dir = rand[i * 5 + 2];
            double sy = Math.cos(dir * rotation * (rFloat3 * 10) * (1 - (rand[i * 5 + 3] * 0.2F))) * subRotationRadius;
            double sx = Math.sin(dir * rotation * (rFloat3 * 10) * (1 - (rand[i * 5 + 4] * 0.2F))) * subRotationRadius;
            float drawY = viewY + (float) sy;
            double renderRadius = 0.4 + sx;
            //endregion

            //region Circular Calculation
            double ox = Math.sin(rotation) * renderRadius;
            double oz = Math.cos(rotation) * renderRadius;
            float drawX = viewX + (float) ox;
            float drawZ = viewZ + (float) oz;
            //endregion

            billboard(buffer, corners, drawX, drawY, drawZ, scale, rCol, gCol, bCol, 1, eMinU, eMaxU, eMinV, eMaxV);

            //region Inner
            scale = 0.01F + (rFloat4 * 0.04F) * (float) Math.sin((animTime + i) / 30) + ((float) mipLevel * 0.05F);
            rotation = i / pCount * (3.141 * 2D) + animTime / 200D;
            rotation -= 0.05F;

            renderRadius = 0.4;
            ox = Math.sin(rotation) * renderRadius;
            oz = Math.cos(rotation) * renderRadius;
            billboard(buffer, corners, viewX + (float) ox, viewY, viewZ + (float) oz, scale, ir, ig, ib, 1, oMinU, oMaxU, oMinV, oMaxV);
        }
    }

}
