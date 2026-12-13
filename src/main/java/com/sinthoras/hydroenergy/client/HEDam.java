package com.sinthoras.hydroenergy.client;

import net.minecraft.client.Minecraft;

import com.sinthoras.hydroenergy.HE;
import com.sinthoras.hydroenergy.HEUtil;
import com.sinthoras.hydroenergy.config.HEConfig;
import com.sinthoras.hydroenergy.network.packet.HEPacketConfigRequest;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public class HEDam {

    private int waterId;
    private float waterLevel;
    private float lastRerenderedWaterLevel;
    private HE.DamMode mode;
    public int limitUp;
    public int limitDown;
    public int limitEast;
    public int limitWest;
    public int limitSouth;
    public int limitNorth;
    private int blockX;
    private int blockY;
    private int blockZ;

    private HE.DamMode pendingMode;
    private int pendingLimitWest;
    private int pendingLimitDown;
    private int pendingLimitNorth;
    private int pendingLimitEast;
    private int pendingLimitUp;
    private int pendingLimitSouth;

    public HEDam(int waterId) {
        this.waterId = waterId;
    }

    public void onConfigUpdate(int blockX, int blockY, int blockZ, HE.DamMode mode, int limitWest, int limitDown,
            int limitNorth, int limitEast, int limitUp, int limitSouth) {
        final boolean changed = this.mode != mode || this.limitWest != limitWest
                || this.limitDown != limitDown
                || this.limitNorth != limitNorth
                || this.limitEast != limitEast
                || this.limitUp != limitUp
                || this.limitSouth != limitSouth;
        final int oldWest = this.limitWest, oldDown = this.limitDown, oldNorth = this.limitNorth;
        final int oldEast = this.limitEast, oldUp = this.limitUp, oldSouth = this.limitSouth;
        this.blockX = blockX;
        this.blockY = blockY;
        this.blockZ = blockZ;

        this.mode = mode;

        this.limitWest = limitWest;
        this.limitDown = limitDown;
        this.limitNorth = limitNorth;
        this.limitEast = limitEast;
        this.limitUp = limitUp;
        this.limitSouth = limitSouth;

        pendingMode = mode;

        pendingLimitWest = limitWest;
        pendingLimitDown = limitDown;
        pendingLimitNorth = limitNorth;
        pendingLimitEast = limitEast;
        pendingLimitUp = limitUp;
        pendingLimitSouth = limitSouth;

        verifyChanges();

        if (changed && this.mode != null) {
            // Old and new area, so removed and added water both get redrawn
            markForRerender(
                    Math.min(oldWest, limitWest),
                    Math.min(oldDown, limitDown),
                    Math.min(oldNorth, limitNorth),
                    Math.max(oldEast, limitEast),
                    Math.max(oldUp, limitUp),
                    Math.max(oldSouth, limitSouth));
        }
    }

    private void markForRerender(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        // Only the limited renderer (forced with Angelica) needs vanilla chunk rebuilds
        if (!HEConfig.useLimitedRendering) {
            return;
        }
        final Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft == null || minecraft.theWorld == null || minecraft.renderGlobal == null) {
            return;
        }
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            return;
        }
        minY = HEUtil.clamp(minY, 0, 255);
        maxY = HEUtil.clamp(maxY, 0, 255);
        minecraft.renderGlobal.markBlockRangeForRenderUpdate(minX, minY, minZ, maxX, maxY, maxZ);
    }

    // Clamp change requests to config limits
    private void verifyChanges() {
        // Swap limits that were entered the wrong way round
        if (pendingLimitWest > pendingLimitEast) {
            final int tmp = pendingLimitWest;
            pendingLimitWest = pendingLimitEast;
            pendingLimitEast = tmp;
        }
        if (pendingLimitNorth > pendingLimitSouth) {
            final int tmp = pendingLimitNorth;
            pendingLimitNorth = pendingLimitSouth;
            pendingLimitSouth = tmp;
        }
        if (pendingLimitDown > pendingLimitUp) {
            final int tmp = pendingLimitDown;
            pendingLimitDown = pendingLimitUp;
            pendingLimitUp = tmp;
        }
        pendingLimitWest = blockX - HEUtil.clamp(blockX - pendingLimitWest, 0, HEConfig.maxWaterSpreadWest);
        pendingLimitDown = Math
                .max(blockY - HEUtil.clamp(blockY - pendingLimitDown, 0, HEConfig.maxWaterSpreadDown), 0);
        pendingLimitNorth = blockZ - HEUtil.clamp(blockZ - pendingLimitNorth, 0, HEConfig.maxWaterSpreadNorth);
        pendingLimitEast = blockX + HEUtil.clamp(pendingLimitEast - blockX, 0, HEConfig.maxWaterSpreadEast);
        pendingLimitUp = Math.min(blockY + HEUtil.clamp(pendingLimitUp - blockY, 0, HEConfig.maxWaterSpreadUp), 255);
        pendingLimitSouth = blockZ + HEUtil.clamp(pendingLimitSouth - blockZ, 0, HEConfig.maxWaterSpreadSouth);
    }

    public void onWaterUpdate(float waterLevel) {
        this.waterLevel = waterLevel;
        final float oldWaterLevel = lastRerenderedWaterLevel;
        // Throttled: only redraw when the surface moved visibly (1/8 block) to avoid constant chunk rebuilds
        if (mode == HE.DamMode.SPREAD && Math.abs(oldWaterLevel - waterLevel) >= 0.125f) {
            lastRerenderedWaterLevel = waterLevel;
            // Redraw the layers between the old and the new water surface
            markForRerender(
                    limitWest,
                    (int) Math.floor(Math.min(oldWaterLevel, waterLevel)) - 1,
                    limitNorth,
                    limitEast,
                    (int) Math.ceil(Math.max(oldWaterLevel, waterLevel)) + 1,
                    limitSouth);
        }
    }

    public boolean renderAsDebug() {
        return mode != HE.DamMode.SPREAD;
    }

    public float getWaterLevelForPhysicsAndLighting() {
        if (mode == HE.DamMode.SPREAD) {
            return waterLevel;
        } else {
            return 0.0f;
        }
    }

    public float getWaterLevelForRendering() {
        if (mode == HE.DamMode.SPREAD) {
            return waterLevel;
        } else {
            return 256.0f;
        }
    }

    public void applyChanges() {
        HE.network.sendToServer(
                new HEPacketConfigRequest(
                        waterId,
                        pendingMode,
                        pendingLimitWest,
                        pendingLimitDown,
                        pendingLimitNorth,
                        pendingLimitEast,
                        pendingLimitUp,
                        pendingLimitSouth));
    }

    public void setMode(HE.DamMode mode) {
        this.pendingMode = mode;
    }

    public HE.DamMode getMode() {
        return pendingMode;
    }

    public void setLimitWest(int limitWest) {
        pendingLimitWest = limitWest;
        verifyChanges();
    }

    public void setLimitDown(int limitDown) {
        pendingLimitDown = limitDown;
        verifyChanges();
    }

    public void setLimitNorth(int limitNorth) {
        pendingLimitNorth = limitNorth;
        verifyChanges();
    }

    public void setLimitEast(int limitEast) {
        pendingLimitEast = limitEast;
        verifyChanges();
    }

    public void setLimitUp(int limitUp) {
        pendingLimitUp = limitUp;
        verifyChanges();
    }

    public void setLimitSouth(int limitSouth) {
        pendingLimitSouth = limitSouth;
        verifyChanges();
    }

    public int getLimitWest() {
        return pendingLimitWest;
    }

    public int getLimitDown() {
        return pendingLimitDown;
    }

    public int getLimitNorth() {
        return pendingLimitNorth;
    }

    public int getLimitEast() {
        return pendingLimitEast;
    }

    public int getLimitUp() {
        return pendingLimitUp;
    }

    public int getLimitSouth() {
        return pendingLimitSouth;
    }

    public int getBlockX() {
        return blockX;
    }

    public int getBlockY() {
        return blockY;
    }

    public int getWaterId() {
        return waterId;
    }

    public int getBlockZ() {
        return blockZ;
    }
}
