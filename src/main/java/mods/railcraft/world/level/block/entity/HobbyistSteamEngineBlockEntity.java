package mods.railcraft.world.level.block.entity;

import mods.railcraft.api.core.CompoundTagKeys;
import mods.railcraft.util.container.AdvancedContainer;
import mods.railcraft.util.container.ContainerMapper;
import mods.railcraft.util.fluids.FluidTools;
import mods.railcraft.world.inventory.HobbyistSteamEngineMenu;
import mods.railcraft.world.level.material.StandardTank;
import mods.railcraft.world.level.material.steam.SolidFuelProvider;
import mods.railcraft.world.level.material.steam.SteamBoiler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;

import javax.annotation.Nullable;

public class HobbyistSteamEngineBlockEntity extends SteamEngineBlockEntity {

    public static final int SLOT_FUEL = 0;
    public static final int SLOT_LIQUID_INPUT = 1;
    public static final int SLOT_LIQUID_PROCESSING = 2;
    public static final int SLOT_LIQUID_OUTPUT = 3;

    private static final int TICKS_PER_BOILER_CYCLE = 20;
    private static final double FUEL_PER_CONVERSION_MULTIPLIER = 1.25;
    private static final float EXPLOSION_POWER = 2.0F;

    private final StandardTank waterTank;
    private final SteamBoiler boiler;
    private final AdvancedContainer container = new AdvancedContainer(4) {
        @Override
        public boolean canPlaceItem(int slot, ItemStack itemStack) {
            return switch (slot) {
                case SLOT_FUEL -> ForgeHooks.getBurnTime(itemStack, null) > 0;
                case SLOT_LIQUID_INPUT -> FluidUtil.getFluidContained(itemStack)
                        .map(fluid -> fluid.getFluid().is(FluidTags.WATER))
                        .orElse(false);
                default -> false;
            };
        }
    }.listener(this);

    private final ContainerMapper fluidContainer =
            ContainerMapper.make(this.container, SLOT_LIQUID_INPUT, 3).ignoreItemChecks();

    private final IItemHandler itemHandler = new InvWrapper(this.container) {
        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return slot == SLOT_LIQUID_OUTPUT
                    ? super.extractItem(slot, amount, simulate)
                    : ItemStack.EMPTY;
        }
    };

    private FluidTools.ProcessState processState = FluidTools.ProcessState.RESET;
    private int processTicks;
    private boolean explode;

    public HobbyistSteamEngineBlockEntity(BlockPos blockPos, BlockState blockState) {
        super(RailcraftBlockEntityTypes.HOBBYIST_STEAM_ENGINE.get(), blockPos, blockState, 4);
        this.waterTank = StandardTank.ofBuckets(4)
                .fillProcessor(this::checkFill)
                .filter(Fluids.WATER)
                .disableDrain();
        this.waterTank.changeCallback(this::setChanged);
        this.tankManager.add(this.waterTank);

        this.boiler = new SteamBoiler(this.waterTank, this.steamTank)
                .setTicksPerCycle(TICKS_PER_BOILER_CYCLE)
                .setEfficiencyModifier(FUEL_PER_CONVERSION_MULTIPLIER)
                .setFuelProvider(new SolidFuelProvider(this.container, SLOT_FUEL) {
                    @Override
                    public float consumeFuel() {
                        return isOverheated() || !isPowered() ? 0 : super.consumeFuel();
                    }
                });
    }

    public StandardTank getWaterTank() {
        return this.waterTank;
    }

    public SteamBoiler getBoiler() {
        return this.boiler;
    }

    public Container getContainer() {
        return this.container;
    }

    @Nullable
    public IItemHandler getItemCap(@Nullable Direction side) {
        return side == this.getFacing() ? null : this.itemHandler;
    }

    private FluidStack checkFill(FluidStack fluidStack) {
        return this.boiler.checkFill(fluidStack, () -> this.explode = true);
    }

    @Override
    protected void serverTick() {
        if (this.explode) {
            this.explode = false;
            var pos = this.getBlockPos();
            this.level.explode(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    EXPLOSION_POWER, Level.ExplosionInteraction.BLOCK);
            return;
        }
        super.serverTick();
    }

    @Override
    protected void burn() {
        super.burn();
        this.boiler.tick(1);

        if (this.processTicks++ >= FluidTools.BUCKET_FILL_TIME) {
            this.processTicks = 0;
            this.processState = FluidTools.processContainer(this.fluidContainer, this.waterTank,
                    FluidTools.ProcessType.DRAIN_ONLY, this.processState);
        }
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new HobbyistSteamEngineMenu(containerId, inventory, this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put(CompoundTagKeys.CONTAINER, this.container.createTag());
        tag.put(CompoundTagKeys.BOILER, this.boiler.serializeNBT());
        tag.putString(CompoundTagKeys.PROCESS_STATE, this.processState.getSerializedName());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        this.container.fromTag(tag.getList(CompoundTagKeys.CONTAINER, Tag.TAG_COMPOUND));
        if (tag.contains(CompoundTagKeys.BOILER, Tag.TAG_COMPOUND)) {
            this.boiler.deserializeNBT(tag.getCompound(CompoundTagKeys.BOILER));
        }
        this.processState = FluidTools.ProcessState.fromTag(tag);
    }
}
