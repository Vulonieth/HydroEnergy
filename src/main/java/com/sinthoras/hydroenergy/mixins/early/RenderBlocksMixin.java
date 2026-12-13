package com.sinthoras.hydroenergy.mixins.early;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.world.IBlockAccess;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.sinthoras.hydroenergy.hooks.HEHooksUtil;

@Mixin(RenderBlocks.class)
public class RenderBlocksMixin {

    // Vanilla fluid rendering takes the corner heights from neighbouring water. Reservoir blocks above the current
    // water level are empty and must not count as water, otherwise vanilla water next to the reservoir (e.g. at a
    // spillway) is drawn at full height.
    @Redirect(
            method = "getLiquidHeight",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/IBlockAccess;getBlock(III)Lnet/minecraft/block/Block;"),
            require = 1)
    private Block redirectGetBlock(IBlockAccess world, int blockX, int blockY, int blockZ) {
        return HEHooksUtil.getBlockForWorldAndEntity(world.getBlock(blockX, blockY, blockZ), blockY);
    }
}
