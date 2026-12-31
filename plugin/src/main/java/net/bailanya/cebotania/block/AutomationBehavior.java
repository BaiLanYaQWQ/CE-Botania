package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.behavior.WorldlyContainerHolder;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;

import java.util.function.Function;

/** Solid devices keep their existing CE states. Inventories and settings live on the block entity. */
class AutomationBehavior extends BukkitBlockBehavior implements EntityBlock {
    private final Function<BlockEntity, DeviceController> factory;
    private int index;

    static void register() {
        BlockBehaviors.register(Key.of("botania:mana_detector"), (block, cfg) -> new Detector(block, ManaDetectorController::new));
        BlockBehaviors.register(Key.of("botania:ender_eye_block"), (block, cfg) -> new Detector(block, EnderOverseerController::new));
        BlockBehaviors.register(Key.of("botania:mana_distributor"), (block, cfg) ->
                new AutomationBehavior(block, e -> new ManaRouterController(e, false)));
        BlockBehaviors.register(Key.of("botania:mana_void"), (block, cfg) ->
                new AutomationBehavior(block, e -> new ManaRouterController(e, true)));
        BlockBehaviors.register(Key.of("botania:turntable"), (block, cfg) ->
                new AutomationBehavior(block, TurntableController::new));
        BlockBehaviors.register(Key.of("botania:open_crate"), (block, cfg) -> new Crate(block, false));
        BlockBehaviors.register(Key.of("botania:crafty_crate"), (block, cfg) -> new Crate(block, true));
    }

    AutomationBehavior(BlockDefinition block, Function<BlockEntity, DeviceController> factory) {
        super(block);
        this.factory = factory;
    }

    @Override public void initControllerId(int index) { this.index = index; }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) { return factory.apply(entity); }

    private DeviceController controller(BlockEntity entity) {
        return entity == null ? null : entity.controller.getAt(DeviceController.class, index);
    }

    final DeviceController at(Object[] args) {
        var world = BukkitAdaptor.adapt(LevelProxy.INSTANCE.getWorld(args[1])).storageWorld();
        return world == null ? null : controller(world.getBlockEntityAtIfLoaded(LocationUtils.fromBlockPos(args[2])));
    }

    @Override public InteractionResult useWithoutItem(UseOnContext ctx, ImmutableBlockState state) {
        return useOnBlock(ctx, state);
    }

    @Override public InteractionResult useOnBlock(UseOnContext ctx, ImmutableBlockState state) {
        return DeviceBehavior.interact(ctx, controller(ctx.getLevel().storageWorld().getBlockEntityAtIfLoaded(ctx.getClickedPos())));
    }

    public static final class Detector extends AutomationBehavior {
        Detector(BlockDefinition block, Function<BlockEntity, DeviceController> factory) { super(block, factory); }
        @Override public boolean isSignalSource(Object block, Object[] args) { return true; }
        @Override public int getSignal(Object block, Object[] args) {
            var detector = at(args);
            return detector == null ? 0 : detector.signal(0);
        }
    }

    public static final class Crate extends AutomationBehavior implements WorldlyContainerHolder {
        private final boolean crafty;

        Crate(BlockDefinition block, boolean crafty) {
            super(block, entity -> new CrateController(entity, crafty));
            this.crafty = crafty;
        }

        @Override public Object getContainer(Object block, Object[] args) {
            return at(args) instanceof CrateController crate ? crate.container : null;
        }
        @Override public boolean hasAnalogOutputSignal(Object block, Object[] args) { return crafty; }
        @Override public int getAnalogOutputSignal(Object block, Object[] args) {
            return at(args) instanceof CrateController crate ? crate.comparatorSignal() : 0;
        }
    }
}
