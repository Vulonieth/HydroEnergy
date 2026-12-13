package com.sinthoras.hydroenergy.hooks;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldEvent;
import net.minecraftforge.event.entity.player.FillBucketEvent;

import com.sinthoras.hydroenergy.HE;
import com.sinthoras.hydroenergy.blocks.HEHydroDamTileEntity;
import com.sinthoras.hydroenergy.blocks.HEWater;
import com.sinthoras.hydroenergy.client.light.HELightManager;
import com.sinthoras.hydroenergy.client.renderer.HEProgram;
import com.sinthoras.hydroenergy.client.renderer.HETessalator;

import com.sinthoras.hydroenergy.config.HEConfig;
import com.sinthoras.hydroenergy.server.HEServer;

import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public class HEHooksEVENT_BUS {

    @SideOnly(Side.CLIENT)
    @SubscribeEvent
    public void onEvent(RenderWorldEvent.Pre event) {
        HELightManager
                .onPreRender(event.renderer.worldObj, event.renderer.posX, event.renderer.posY, event.renderer.posZ);
    }

    @SideOnly(Side.CLIENT)
    @SubscribeEvent
    public void onEvent(RenderWorldEvent.Post event) {
        HETessalator.onPostRender(event.renderer.posX, event.renderer.posY, event.renderer.posZ);
    }

    @SideOnly(Side.CLIENT)
    @SubscribeEvent
    public void onEvent(RenderGameOverlayEvent.Text event) {
        if (Minecraft.getMinecraft().gameSettings.showDebugInfo) {
            event.right.add("HydroEnergy GPU RAM: " + (HETessalator.getGpuMemoryUsage() >> 20) + "MB"); // Byte / 1024 /
                                                                                                        // 1024
        }
    }

    @SideOnly(Side.CLIENT)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onEvent(EntityViewRenderEvent.FogColors event) {
        HEProgram.setFogColor(event.red, event.green, event.blue);
    }

    // Lets players fill buckets from the reservoir. The water block stays, the lake level drops by one bucket.
    @SubscribeEvent
    public void onEvent(FillBucketEvent event) {
        final MovingObjectPosition target = event.target;
        if (target == null || target.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK || event.world == null) {
            return;
        }
        final Block block = event.world.getBlock(target.blockX, target.blockY, target.blockZ);
        if (!(block instanceof HEWater)) {
            return;
        }
        final HEWater water = (HEWater) block;
        final int waterId = water.getWaterId();
        if (waterId < 0 || waterId >= HEConfig.maxDams) {
            event.setCanceled(true);
            return;
        }
        final boolean isSpreadMode;
        if (event.world.isRemote) {
            // On the client the water level used for physics is already 0 outside of spread mode
            isSpreadMode = true;
        } else {
            isSpreadMode = HEServer.instance != null && HEServer.instance.getMode(waterId) == HE.DamMode.SPREAD;
        }
        // Only where real (visible) water stands; never let vanilla remove the dam's water block
        final boolean hasWater = isSpreadMode
                && Math.floor(water.getWaterLevel() - HEConfig.clippingOffset) >= target.blockY;
        if (!HEConfig.allowBucketFilling || !hasWater) {
            event.setCanceled(true);
            return;
        }
        if (!event.world.isRemote) {
            // The water is taken from the reservoir: the dam loses the energy of one bucket at the surface
            final HEHydroDamTileEntity controller = HEServer.instance.getLoadedController(waterId);
            if (controller == null || !controller.takeWaterForBucket()) {
                event.setCanceled(true);
                return;
            }
        }
        event.result = new ItemStack(Items.water_bucket);
        event.setResult(Event.Result.ALLOW);
    }
}
