package com.sinthoras.hydroenergy.blocks;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.*;
import static gregtech.api.util.GTStructureUtility.ofHatchAdder;
import static gregtech.api.util.GTUtility.filterValidMTEs;

import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.jetbrains.annotations.NotNull;

import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizons.modularui.api.math.Alignment;
import com.gtnewhorizons.modularui.api.screen.ModularWindow;
import com.gtnewhorizons.modularui.api.screen.UIBuildContext;
import com.gtnewhorizons.modularui.common.widget.DynamicPositionedColumn;
import com.gtnewhorizons.modularui.common.widget.FakeSyncWidget;
import com.gtnewhorizons.modularui.common.widget.SlotWidget;
import com.gtnewhorizons.modularui.common.widget.TextWidget;
import com.sinthoras.hydroenergy.HE;
import com.sinthoras.hydroenergy.HETags;
import com.sinthoras.hydroenergy.HEUtil;
import com.sinthoras.hydroenergy.client.gui.HEGuiHandler;
import com.sinthoras.hydroenergy.config.HEConfig;
import com.sinthoras.hydroenergy.server.HEDam;
import com.sinthoras.hydroenergy.server.HEServer;

import cpw.mods.fml.common.network.internal.FMLNetworkHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.structure.error.StructureError;
import gregtech.api.util.GTUtility;
import gregtech.api.util.MultiblockTooltipBuilder;
import tectech.thing.metaTileEntity.multi.base.TTMultiblockBase;
import tectech.thing.metaTileEntity.multi.base.render.TTRenderedExtendedFacingTexture;

public class HEHydroDamTileEntity extends TTMultiblockBase implements IConstructable {

    private static IIconContainer Screen;
    private static final int steelTextureIndex = 16;
    private static final int concreteBlockMeta = 8;
    private int waterId = -1;
    private long euStored = 0;
    private boolean spillwayPlaced = false;
    private int spillwayPlacedX, spillwayPlacedY, spillwayPlacedZ;
    private long euCapacity = 0;
    private long euCapacityGui = 0;
    private int euPerTickIn = 0;
    private int euPerTickOut = 0;
    private final HEUtil.AveragedRingBuffer euPerTickOutAverage = new HEUtil.AveragedRingBuffer(64);
    private final HEUtil.AveragedRingBuffer euPerTickInAverage = new HEUtil.AveragedRingBuffer(64);

    private static final IStructureDefinition<HEHydroDamTileEntity> multiblockDefinition = StructureDefinition
            .<HEHydroDamTileEntity>builder()
            .addShape(
                    HETags.structurePieceMain,
                    transpose(
                            new String[][] { { "HHHHH", "CCCCC", "CCCCC", "CCCCC", "CCCCC" },
                                    { "HHHHH", "C   C", "C   C", "C   C", "C   C" },
                                    { "HHHHH", "C   C", "C   C", "C   C", "C   C" },
                                    { "HH~HH", "C   C", "C   C", "C   C", "C   C" },
                                    { "HHHHH", "CCCCC", "CCCCC", "CCCCC", "CCCCC" } }))
            .addElement(
                    'H',
                    ofChain(
                            ofHatchAdder(
                                    HEHydroDamTileEntity::addClassicToMachineList,
                                    steelTextureIndex,
                                    GregTechAPI.sBlockConcretes,
                                    concreteBlockMeta),
                            ofBlockAnyMeta(GregTechAPI.sBlockConcretes, concreteBlockMeta)))
            .addElement('C', ofBlockAnyMeta(GregTechAPI.sBlockConcretes, concreteBlockMeta)).build();

    public HEHydroDamTileEntity(String name) {
        super(name);

        // Disable maintenance requirements at block placement
        mWrench = true;
        mScrewdriver = true;
        mSoftMallet = true;
        mHardHammer = true;
        mSolderingTool = true;
        mCrowbar = true;
    }

    public HEHydroDamTileEntity(int id, String name, String nameRegional) {
        super(id, name, nameRegional);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity tileEntity) {
        return new HEHydroDamTileEntity(mName);
    }

    @Override
    public void checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack, List<StructureError> errors) {
        checkPiece(HETags.structurePieceMain, 2, 3, 0, errors);
    }

    @Override
    public void construct(ItemStack itemStack, boolean hintsOnly) {
        buildPiece(HETags.structurePieceMain, itemStack, hintsOnly, 2, 3, 0);
    }

    @Override
    public IStructureDefinition<HEHydroDamTileEntity> getStructure_EM() {
        return multiblockDefinition;
    }

    @Override
    protected @NotNull CheckRecipeResult checkProcessing_EM() {
        mMaxProgresstime = 1;
        return CheckRecipeResultRegistry.SUCCESSFUL;
    }

    private float getMaxGuiPressure() {
        return HEConfig.pressureIncreasePerTier * getVoltageTier();
    }

    private int getVoltageTier() {
        boolean configCircuitIsPresent = mInventory != null && mInventory[1] != null
                && mInventory[1].getItem() == GTUtility.getIntegratedCircuit(0).getItem();
        return configCircuitIsPresent ? HEUtil.clamp(mInventory[1].getItemDamage(), 1, GTValues.V.length - 1) : 1;
    }

    @Override
    public boolean onRunningTick(ItemStack stack) {
        if (waterId < 0 || waterId >= HEConfig.maxDams) return false; // Do nothing if waterID is invalid
        mProgresstime = 0;
        euPerTickIn = 0;
        euPerTickOut = 0;

        euCapacity = HEServer.instance.getEuCapacity(waterId);
        euStored = HEUtil.clamp(euStored, 0, euCapacity);
        euCapacityGui = HEServer.instance
                .getEuCapacityAt(waterId, (int) (getBaseMetaTileEntity().getYCoord() + getMaxGuiPressure()));

        final int waterLevelOverController = (int) (HEServer.instance.getWaterLevel(waterId)
                - getBaseMetaTileEntity().getYCoord());
        getStoredFluids().forEach(fluidStack -> {
            if (fluidStack.getFluidID() == HE.pressurizedWater.getID()
                    && HE.pressurizedWater.getPressure(fluidStack) >= waterLevelOverController) {
                final long availableEnergy = (long) (fluidStack.amount * HEConfig.euPerMilliBucket);
                final long storableEnergy = Math.min(euCapacity - euStored, availableEnergy);
                fluidStack.amount -= storableEnergy;
                euStored += storableEnergy;
                euPerTickIn += storableEnergy;
            }
        });

        // Natural inflow: plain Water flowing into the reservoir adds energy depending on the head
        if (HEConfig.inflowEuPerMilliBucketPerBlockHead > 0.0f && HEConfig.maxInflowMilliBucketPerTick > 0) {
            final int head = Math.max(1, waterLevelOverController);
            final float euPerMilliBucket = HEConfig.inflowEuPerMilliBucketPerBlockHead * head;
            int inflowBudget = HEConfig.maxInflowMilliBucketPerTick;
            for (FluidStack fluidStack : getStoredFluids()) {
                if (inflowBudget <= 0 || euStored >= euCapacity) break;
                if (fluidStack == null || fluidStack.getFluid() != FluidRegistry.WATER || fluidStack.amount <= 0) {
                    continue;
                }
                final long freeEu = euCapacity - euStored;
                final int maxByCapacity = (int) Math.min(Integer.MAX_VALUE, (long) Math.ceil(freeEu / euPerMilliBucket));
                final int taken = Math.min(fluidStack.amount, Math.min(inflowBudget, maxByCapacity));
                if (taken <= 0) continue;
                final long addedEu = Math.min(freeEu, (long) (taken * euPerMilliBucket));
                fluidStack.amount -= taken;
                inflowBudget -= taken;
                euStored += addedEu;
                euPerTickIn += addedEu;
            }
        }

        final int availableOutput = (int) Math.min(HEConfig.damDrainPerSecond, euStored);
        final int availableOutputAsWater = (int) (availableOutput * HEConfig.milliBucketPerEU);
        if (availableOutput > 0) {
            final int distributedFluid = distributeFluid(new FluidStack(HE.pressurizedWater, availableOutputAsWater));
            final long distributedEu = (long) (distributedFluid * HEConfig.euPerMilliBucket);
            euStored -= distributedEu;
            euPerTickOut += distributedEu;
        }

        if (getBaseMetaTileEntity().getWorld().isRaining()) {
            final long rainingEuGeneration = (long) (HEServer.instance.getRainedOnBlocks(waterId)
                    * HEConfig.waterBonusPerSurfaceBlockPerRainTick);
            final long addedEu = Math.min(euCapacity - euStored, rainingEuGeneration);
            euStored += addedEu;
            euPerTickIn += addedEu;
        }

        // Overflow: a full reservoir lets surplus water go. With a spillway (an opening in the reservoir
        // boundary) the surplus leaves there as real water, like a river flowing through the lake. Without one,
        // surplus plain Water goes to locked output hatches.
        final HEDam dam = HEServer.instance.getDam(waterId);
        boolean overflowing = false;
        if (euCapacity > 0 && euStored >= euCapacity) {
            int overflowBudget = HEConfig.maxInflowMilliBucketPerTick;
            boolean surplusWater = false;
            for (FluidStack fluidStack : getStoredFluids()) {
                if (fluidStack == null || fluidStack.getFluid() != FluidRegistry.WATER || fluidStack.amount <= 0) {
                    continue;
                }
                surplusWater = true;
                if (overflowBudget <= 0) continue;
                final int offered = Math.min(fluidStack.amount, overflowBudget);
                int passed = distributeOverflow(offered);
                if (dam.hasSpillway()) {
                    // Whatever the hatches do not take flows over the spillway
                    passed = offered;
                }
                fluidStack.amount -= passed;
                overflowBudget -= passed;
            }
            overflowing = surplusWater || getBaseMetaTileEntity().getWorld().isRaining();
        }

        // Spillway outflow: water standing above the spillway floor runs off, the more the higher it stands.
        // Without further inflow the level sinks back to the spillway floor; a steady inflow settles at a level
        // above it that matches its strength, like a river flowing through the lake.
        float spillwayDepth = 0.0f;
        if (dam.hasSpillway()) {
            final int controllerY = getBaseMetaTileEntity().getYCoord();
            final int spillwayY = dam.getSpillwayY();
            if (spillwayY >= controllerY) {
                final long floorEu = spillwayY - 1 >= controllerY ? HEServer.instance.getEuCapacityAt(waterId, spillwayY - 1)
                        : 0;
                final long layerEu = HEServer.instance.getEuCapacityAt(waterId, spillwayY) - floorEu;
                final long aboveFloorEu = euStored - floorEu;
                if (layerEu > 0 && aboveFloorEu > 0) {
                    final float fraction = HEUtil.clamp((float) aboveFloorEu / layerEu, 0.0f, 1.0f);
                    spillwayDepth = fraction * 0.875f;
                    final int head = Math.max(1, spillwayY - controllerY + 1);
                    final float maxOutflowEu = HEConfig.maxInflowMilliBucketPerTick
                            * HEConfig.inflowEuPerMilliBucketPerBlockHead
                            * head;
                    final long outflowEu = Math.min(aboveFloorEu, Math.max(1L, (long) (fraction * maxOutflowEu)));
                    euStored -= outflowEu;
                    overflowing = true;
                }
            }
        }
        if (getBaseMetaTileEntity().getTimer() % 200 == 0 && dam.scanForSpillway(getBaseMetaTileEntity().getWorld())) {
            HEServer.instance.notifyOwner(waterId, "Dam " + waterId + ": " + HEServer.instance.getSpillwayDescription(waterId));
        }
        if (getBaseMetaTileEntity().getTimer() % 10 == 0) {
            updateVisibleOverflow(dam, overflowing && HEConfig.visibleOverflow, spillwayDepth);
        }

        euPerTickInAverage.addValue(euPerTickIn);
        euPerTickOutAverage.addValue(euPerTickOut);

        HEServer.instance.setWaterLevel(waterId, euStored);
        return true;
    }

    // Puts plain Water into output hatches that are locked to Water or locked while empty. Returns the amount placed.
    private int distributeOverflow(int amount) {
        int remaining = amount;
        for (MTEHatchOutput hatch : filterValidMTEs(mOutputHatches)) {
            if (remaining <= 0) break;
            if (!hatch.isFluidLocked()) continue;
            final Fluid lockedFluid = hatch.getLockedFluid();
            if (lockedFluid != null && lockedFluid != FluidRegistry.WATER) continue;
            FluidStack currentFluid = hatch.getFillableStack();
            if (currentFluid == null || currentFluid.getFluid() == null) {
                currentFluid = new FluidStack(FluidRegistry.WATER, 0);
            }
            if (currentFluid.getFluid() != FluidRegistry.WATER) continue;
            final int placed = Math.min(hatch.getCapacity() - currentFluid.amount, remaining);
            if (placed <= 0) continue;
            currentFluid.amount += placed;
            hatch.setFillableStack(currentFluid);
            remaining -= placed;
        }
        return amount - remaining;
    }

    // Visible overflow: a water source at the spillway (or, without one, in front of the top edge of the dam front)
    // while the reservoir overflows. It is removed again when the overflow stops.
    private void updateVisibleOverflow(HEDam dam, boolean active, float spillwayDepth) {
        final IGregTechTileEntity base = getBaseMetaTileEntity();
        final World world = base.getWorld();
        if (world == null || world.isRemote) return;

        final int x, y, z;
        if (dam.hasSpillway()) {
            x = dam.getSpillwayX();
            y = dam.getSpillwayY();
            z = dam.getSpillwayZ();
        } else {
            final ForgeDirection front = getExtendedFacing().getDirection();
            x = base.getXCoord() + front.offsetX;
            y = base.getYCoord() + 3;
            z = base.getZCoord() + front.offsetZ;
        }

        // Remove a source placed before if the overflow stopped or the spillway moved
        if (spillwayPlaced && (!active || x != spillwayPlacedX || y != spillwayPlacedY || z != spillwayPlacedZ)) {
            if (world.blockExists(spillwayPlacedX, spillwayPlacedY, spillwayPlacedZ)) {
                final Block placed = world.getBlock(spillwayPlacedX, spillwayPlacedY, spillwayPlacedZ);
                if (placed == Blocks.water || placed == Blocks.flowing_water) {
                    world.setBlockToAir(spillwayPlacedX, spillwayPlacedY, spillwayPlacedZ);
                }
                setReservoirMetaAround(world, spillwayPlacedX, spillwayPlacedY, spillwayPlacedZ, 0);
            }
            spillwayPlaced = false;
        }
        if (!active || !world.blockExists(x, y, z)) return;

        // Height of the outflowing water follows the water depth over the spillway floor (vanilla water heights:
        // a source is 8/9 high, flowing water with meta m is (8 - m) / 9 high). Without a spillway: a source.
        final int meta;
        if (!dam.hasSpillway() || spillwayDepth >= 0.8f) {
            meta = 0;
        } else {
            meta = HEUtil.clamp(Math.round(8.0f - 9.0f * spillwayDepth), 1, 7);
        }
        final Block block = world.getBlock(x, y, z);
        if (block == Blocks.water || block == Blocks.flowing_water || block.isAir(world, x, y, z)) {
            // Flowing water: still water would not start to flow on its own
            if (block != Blocks.flowing_water || world.getBlockMetadata(x, y, z) != meta) {
                world.setBlock(x, y, z, Blocks.flowing_water, meta, 3);
            }
            // Vanilla water takes the height of neighbouring water from its metadata, and flowing water settles one
            // step below its highest neighbour. Give the reservoir blocks right next to the outflow the level one
            // step above the outflow, so the outflow starts at the reservoir surface and stays stable (no flicker).
            setReservoirMetaAround(world, x, y, z, Math.max(0, meta - 1));
            spillwayPlaced = true;
            spillwayPlacedX = x;
            spillwayPlacedY = y;
            spillwayPlacedZ = z;
        } else if (dam.hasSpillway()) {
            // The spillway has been closed in the meantime
            dam.clearSpillway();
        }
    }

    private int distributeFluid(FluidStack fluidStack) {
        final int availableFluid = fluidStack.amount;
        for (MTEHatchOutput hatch : filterValidMTEs(mOutputHatches)) {
            if (!hatch.outputsLiquids()) {
                continue;
            }
            if (hatch.isFluidLocked() && !fluidStack.getFluid().equals(hatch.getLockedFluid())) {
                // Locked hatches are reserved: either for the locked fluid or as overflow (spillway) hatches
                continue;
            }

            FluidStack currentFluid = hatch.getFillableStack();
            if (currentFluid == null || currentFluid.getFluid().getID() <= 0) {
                currentFluid = new FluidStack(HE.pressurizedWater, 0);
            }
            if (currentFluid.getFluid().getID() == HE.pressurizedWater.getID()) {
                final int availableSpace = hatch.getCapacity() - currentFluid.amount;
                final int placedFluid = Math.min(availableSpace, fluidStack.amount);
                fluidStack.amount -= placedFluid;
                currentFluid.amount += placedFluid;
                hatch.setFillableStack(currentFluid);
            }
        }
        return availableFluid - fluidStack.amount;
    }

    @Override
    public void onScrewdriverRightClick(ForgeDirection side, EntityPlayer player, float blockX, float blockY,
            float blockZ, ItemStack tool) {
        if (waterId < 0 || waterId >= HEConfig.maxDams) {
            HE.error(HE.ERROR_serverIdsOutOfBounds);
            return;
        }
        if (!player.isSneaking()) {
            if (getBaseMetaTileEntity().isServerSide()) {
                FMLNetworkHandler.openGui(
                        player,
                        HETags.MODID,
                        HEGuiHandler.HydroDamConfigurationGuiId,
                        getBaseMetaTileEntity().getWorld(),
                        getBaseMetaTileEntity().getXCoord(),
                        getBaseMetaTileEntity().getYCoord(),
                        getBaseMetaTileEntity().getZCoord());
            }
        }
    }

    @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister blockIconRegister) {
        Screen = Textures.BlockIcons.custom("iconsets/he_dam");
        super.registerIcons(blockIconRegister);
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity baseMetaTileEntity, ForgeDirection side, ForgeDirection facing,
            int colorIndex, boolean isActive, boolean hasRedstoneSignal) {
        if (side == facing) {
            return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(steelTextureIndex),
                    new TTRenderedExtendedFacingTexture(Screen) };
        } else {
            return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(steelTextureIndex) };
        }
    }

    @Override
    public boolean doRandomMaintenanceDamage() {
        // Disable maintenance events
        return true;
    }

    @Override
    public void onFirstTick_EM(IGregTechTileEntity baseMetaTileEntity) {
        if (waterId == -1 && getBaseMetaTileEntity().isServerSide()) {
            ForgeDirection direction = getExtendedFacing().getDirection();
            final int offsetX;
            final int offsetY = 1;
            final int offsetZ;
            if (direction == ForgeDirection.WEST) {
                offsetX = 2;
                offsetZ = 0;
            } else if (direction == ForgeDirection.NORTH) {
                offsetX = 0;
                offsetZ = 2;
            } else if (direction == ForgeDirection.EAST) {
                offsetX = -2;
                offsetZ = 0;
            } else {
                offsetX = 0;
                offsetZ = -2;
            }
            waterId = HEServer.instance.onPlacecontroller(
                    getBaseMetaTileEntity().getOwnerName(),
                    getBaseMetaTileEntity().getWorld().provider.dimensionId,
                    getBaseMetaTileEntity().getXCoord(),
                    getBaseMetaTileEntity().getYCoord(),
                    getBaseMetaTileEntity().getZCoord(),
                    getBaseMetaTileEntity().getXCoord() + offsetX,
                    getBaseMetaTileEntity().getYCoord() + offsetY,
                    getBaseMetaTileEntity().getZCoord() + offsetZ);
            markDirty();
        }
        super.onFirstTick_EM(baseMetaTileEntity);
    }

    @Override
    public void onRemoval() {
        if (getBaseMetaTileEntity().isServerSide()) {
            HEServer.instance.onBreakController(waterId);
        }
        super.onRemoval();
    }

    @Override
    public void saveNBTData(NBTTagCompound compound) {
        super.saveNBTData(compound);
        compound.setInteger(HETags.waterId, waterId);
        compound.setLong(HETags.waterStored, euStored);
        compound.setLong(HETags.waterCapacity, euCapacity);
        compound.setBoolean("heSpillway", spillwayPlaced);
        compound.setInteger("heSpillwayX", spillwayPlacedX);
        compound.setInteger("heSpillwayY", spillwayPlacedY);
        compound.setInteger("heSpillwayZ", spillwayPlacedZ);
    }

    @Override
    public void loadNBTData(NBTTagCompound compound) {
        super.loadNBTData(compound);
        waterId = compound.getInteger(HETags.waterId);
        euStored = compound.getLong(HETags.waterStored);
        euCapacity = compound.getLong(HETags.waterCapacity);
        spillwayPlaced = compound.getBoolean("heSpillway");
        spillwayPlacedX = compound.getInteger("heSpillwayX");
        spillwayPlacedY = compound.getInteger("heSpillwayY");
        spillwayPlacedZ = compound.getInteger("heSpillwayZ");
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        final MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        tt.addMachineType("Hydro Dam");
        tt.addInfo("Input is pressurized water from Hydro Pumps");
        tt.addInfo("Output is pressurized water for Hydro Turbines");
        tt.addInfo("Requires an Input and Output Hatch on the front!");
        tt.beginStructureBlock(5, 5, 5, true);
        tt.addController("Front Center");
        tt.addInputHatch("Any Casing", 1);
        tt.addOutputHatch("Any Casing", 1);
        tt.addStructureInfo("Fill the rest with Light Concrete");
        tt.addStructureInfo("No Maintenance Hatch required!");
        tt.toolTipFinisher();
        return tt;
    }

    // Sets the metadata (used by vanilla water rendering as fluid level) of this dam's reservoir blocks around a block
    private void setReservoirMetaAround(World world, int x, int y, int z, int meta) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                final int nx = x + dx, nz = z + dz;
                if (!world.blockExists(nx, y, nz)) continue;
                final Block neighbor = world.getBlock(nx, y, nz);
                if (neighbor instanceof HEWater && ((HEWater) neighbor).getWaterId() == waterId
                        && world.getBlockMetadata(nx, y, nz) != meta) {
                    world.setBlockMetadataWithNotify(nx, y, nz, meta, 2);
                }
            }
        }
    }

    /**
     * Removes the energy equivalent of one bucket of water from the surface layer of the reservoir. Returns false if
     * there is not enough water above the controller.
     */
    public boolean takeWaterForBucket() {
        if (waterId < 0 || waterId >= HEConfig.maxDams) {
            return false;
        }
        final int controllerY = getBaseMetaTileEntity().getYCoord();
        final float waterLevel = HEServer.instance.getWaterLevel(waterId);
        final int surfaceLayerY = (int) Math.ceil(waterLevel) - 1;
        final int head = surfaceLayerY - controllerY + 1;
        if (head < 1) {
            return false;
        }
        final long euPerBucket = (long) (HE.bucketToMilliBucket * HEConfig.euPerMilliBucket * head);
        if (euStored < euPerBucket) {
            return false;
        }
        euStored -= euPerBucket;
        euCapacity = HEServer.instance.getEuCapacity(waterId);
        HEServer.instance.setWaterLevelNow(waterId, euStored);
        getBaseMetaTileEntity().markDirty();
        return true;
    }

    /** Sets the stored energy so that it matches the given water level (used by /hesetwater). */
    public void setEuStoredForWaterLevel(float waterLevel) {
        if (waterId < 0 || waterId >= HEConfig.maxDams) {
            return;
        }
        euCapacity = HEServer.instance.getEuCapacity(waterId);
        final int controllerY = getBaseMetaTileEntity().getYCoord();
        if (waterLevel <= controllerY) {
            euStored = 0;
        } else {
            final int layerY = HEUtil.clamp((int) Math.floor(waterLevel), controllerY, 255);
            final long fullLayers = layerY - 1 >= controllerY ? HEServer.instance.getEuCapacityAt(waterId, layerY - 1)
                    : 0;
            final long layerCapacity = HEServer.instance.getEuCapacityAt(waterId, layerY) - fullLayers;
            final float fraction = HEUtil.clamp(waterLevel - layerY, 0.0f, 1.0f);
            euStored = HEUtil.clamp(fullLayers + (long) (layerCapacity * fraction), 0, euCapacity);
        }
        HEServer.instance.setWaterLevelNow(waterId, euStored);
        getBaseMetaTileEntity().markDirty();
    }

    public long getEuStored() {
        return euStored;
    }

    public long getEuCapacity() {
        return euCapacityGui;
    }

    public int getEuPerTickIn() {
        return (int) euPerTickInAverage.getAverage();
    }

    public int getEuPerTickOut() {
        return (int) euPerTickOutAverage.getAverage();
    }

    public int getWaterId() {
        return waterId;
    }

    @Override
    public boolean isPowerPassButtonEnabled() {
        return false;
    }

    @Override
    public boolean isSafeVoidButtonEnabled() {
        return false;
    }

    @Override
    public boolean isAllowedToWorkButtonEnabled() {
        return true;
    }

    @Override
    public void addUIWidgets(ModularWindow.Builder builder, UIBuildContext buildContext) {
        super.addUIWidgets(builder, buildContext);

        builder.widget(new FakeSyncWidget.IntegerSyncer(() -> waterId, val -> waterId = val))
                .widget(
                        TextWidget.dynamicString(() -> "Hydro Dam (" + GTValues.VN[getVoltageTier()] + ")")
                                .setSynced(false).setDefaultColor(COLOR_TEXT_WHITE.get()).setPos(7, 8))
                .widget(
                        new TextWidget(StatCollector.translateToLocal("gt.interact.desc.mb.running"))
                                .setDefaultColor(COLOR_TEXT_WHITE.get()).setPos(7, 16))
                .widget(TextWidget.dynamicString(() -> {
                    if (getFillMultiplier() > 1.0f) {
                        return "Please upgrade circuit config (>" + getVoltageTier() + ").";
                    } else {
                        return "";
                    }
                }).setSynced(false).setDefaultColor(COLOR_TEXT_GRAY.get()).setPos(7, 84))
                .widget(
                        TextWidget.dynamicString(() -> euStored + " EU / " + euCapacity + " EU").setSynced(false)
                                .setDefaultColor(COLOR_TEXT_WHITE.get()).setPos(99 - 3 - 26, 35).attachSyncer(
                                        new FakeSyncWidget.LongSyncer(() -> euStored, val -> euStored = val),
                                        builder,
                                        (widget, val) -> {
                                            if (widget.isClient()) {
                                                FontRenderer fontRenderer = Minecraft.getMinecraft().fontRenderer;
                                                widget.setPos(
                                                        99 - fontRenderer.getStringWidth("/") / 2
                                                                - fontRenderer.getStringWidth(euStored + " EU "),
                                                        35);
                                            }
                                        }))
                .widget(new FakeSyncWidget.LongSyncer(() -> euCapacity, val -> euCapacity = val))
                .widget(TextWidget.dynamicString(() -> {
                    float fillMultiplier = getFillMultiplier();
                    if (fillMultiplier > 1.0f) {
                        return ">100.00%";
                    } else {
                        return String.format("%.2f", fillMultiplier * 100.0f) + "%";
                    }
                }).setSynced(false).setDefaultColor(COLOR_TEXT_WHITE.get()).setPos(99 - 50, 45 + 5).setSize(50 * 2, 9))
                .widget(
                        TextWidget.dynamicString(() -> "IN: " + euPerTickIn + " EU/t").setSynced(false)
                                .setDefaultColor(COLOR_TEXT_WHITE.get()).setPos(7, 45 + 20))
                .widget(new FakeSyncWidget.IntegerSyncer(() -> euPerTickIn, val -> euPerTickIn = val))
                .widget(
                        TextWidget.dynamicString(() -> "OUT: " + euPerTickOut + " EU/t").setSynced(false)
                                .setDefaultColor(COLOR_TEXT_WHITE.get()).setTextAlignment(Alignment.CenterRight)
                                .setPos(7 + 184 - 100, 45 + 20).setSize(100, 9))
                .widget(new FakeSyncWidget.IntegerSyncer(() -> euPerTickOut, val -> euPerTickOut = val))
                .widget(TextWidget.dynamicString(() -> {
                    if (getFillMultiplier() > 1.0f) {
                        return "Please upgrade circuit config (>" + getVoltageTier() + ").";
                    } else {
                        return "Click me with a screwdriver.";
                    }
                }).setSynced(false).setDefaultColor(COLOR_TEXT_GRAY.get()).setPos(7, 84));
    }

    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {}

    private float getFillMultiplier() {
        return euCapacity == 0.0f ? 0.0f : ((float) euStored) / ((float) euCapacity);
    }
}
