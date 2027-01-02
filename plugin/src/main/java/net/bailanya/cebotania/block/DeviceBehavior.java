package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.behavior.WorldlyContainerHolder;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

import java.util.function.Function;

public class DeviceBehavior extends WaterloggedBlockBehavior implements EntityBlock {
    private final Function<BlockEntity, DeviceController> create;
    private int index;

    public static void register() {
        AutomationBehavior.register();
        for (var kind : DrumController.Kind.values()) {
            BlockBehaviors.register(Key.of("botania", kind.id), (block, section) ->
                    new DeviceBehavior(block, BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class),
                            entity -> new DrumController(entity, kind)));
        }
        BlockBehaviors.register(Key.of("botania:forest_eye"), (block, section) ->
                new AnimalCounter(block, BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class)));
        BlockBehaviors.register(Key.of("botania:spawner_claw"), (block, section) ->
                new DeviceBehavior(block, BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class),
                        LifeImbuerController::new));
        BlockBehaviors.register(BifrostBehavior.KEY, (block, section) -> new BifrostBehavior(block));
        BlockBehaviors.register(Key.of("botania:hourglass"), (block, section) ->
                new Hourglass(block, BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class)));
        BlockBehaviors.register(Key.of("botania:avatar"), (block, section) ->
                new DeviceBehavior(block, BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class),
                        AvatarController::new));
        BlockBehaviors.register(Key.of("botania:animated_torch"), (block, section) ->
                new SignalDevice(block, BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class),
                        AnimatedTorchController::new));
        BlockBehaviors.register(Key.of("botania:prism"), (block, section) ->
                new DeviceBehavior(block,
                        BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class),
                        ManaPrismController::new));
        BlockBehaviors.register(Key.of("botania:mana_flame"), (block, section) ->
                new DeviceBehavior(block,
                        BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class),
                        ManaFlameController::new));
    }

    public static void showWandStatus(Player player) {
        var inventory = player.getInventory();
        if (!BotaniaItems.isAny(inventory.getItemInMainHand(), BotaniaItems.WAND)
                && !BotaniaItems.isAny(inventory.getItemInOffHand(), BotaniaItems.WAND)) return;
        var block = player.getTargetBlockExact(8);
        if (block == null) return;
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null || state.isEmpty()) return;
        if (state.behavior().getFirst(DeviceBehavior.class) == null
                && state.behavior().getFirst(AutomationBehavior.class) == null) return;
        var world = BukkitAdaptor.adapt(block.getWorld()).storageWorld();
        if (world == null) return;
        var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        var entity = world.getBlockEntityAtIfLoaded(pos);
        if (entity == null) return;
        var device = entity.controller.get(DeviceController.class, 0);
        if (device instanceof ForestEyeController eye) player.sendActionBar(eye.status());
        if (device instanceof LifeImbuerController claw) player.sendActionBar(Component.text("生命灌注器  " + claw.mana() + " 魔力"));
        if (device instanceof TurntableController table) player.sendActionBar(table.status());
        if (device instanceof CrateController crate) player.sendActionBar(crate.status());
        if (device instanceof HourglassController timer) player.sendActionBar(timer.status());
        if (device instanceof AnimatedTorchController torch) player.sendActionBar(torch.status());
        if (device instanceof AvatarController avatar) {
            String name = avatar.rodId().isEmpty() ? "未插入法杖" : BotaniaItems.displayName(avatar.rodId());
            player.sendActionBar(Component.text("活木化身  " + name + "  " + avatar.mana() + " 魔力"
                    + (avatar.enabled() ? "" : "  红石停机")));
        }
    }

    private DeviceBehavior(BlockDefinition block, Property<Boolean> wet, Function<BlockEntity, DeviceController> create) {
        super(block, wet);
        this.create = create;
    }

    @Override public void initControllerId(int index) { this.index = index; }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) { return create.apply(entity); }

    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var placed = super.updateStateForPlacement(context, state);
        if (placed == null || placed.getProperty("facing") == null) return placed;
        return ImmutableBlockState.with(placed, placed.<Direction>getProperty("facing"), context.getHorizontalDirection().opposite());
    }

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
        return interact(ctx, controller(ctx.getLevel().storageWorld().getBlockEntityAtIfLoaded(ctx.getClickedPos())));
    }

    static InteractionResult interact(UseOnContext ctx, DeviceController device) {
        if (ctx.getPlayer() == null || !(ctx.getPlayer().platformPlayer() instanceof Player player)
                || player.getGameMode() == GameMode.SPECTATOR) return InteractionResult.PASS;
        var hand = ctx.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        return device != null && device.interact(player, hand, player.getInventory().getItem(hand))
                ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
    }

    public static final class AnimalCounter extends DeviceBehavior {
        AnimalCounter(BlockDefinition block, Property<Boolean> wet) { super(block, wet, ForestEyeController::new); }
        @Override public boolean hasAnalogOutputSignal(Object block, Object[] args) { return true; }
        @Override public int getAnalogOutputSignal(Object block, Object[] args) {
            return at(args) instanceof ForestEyeController eye ? eye.comparatorSignal() : 0;
        }
    }

    public static class SignalDevice extends DeviceBehavior {
        private SignalDevice(BlockDefinition block, Property<Boolean> wet, Function<BlockEntity, DeviceController> create) {
            super(block, wet, create);
        }
        @Override public boolean isSignalSource(Object block, Object[] args) { return true; }
        @Override public int getSignal(Object block, Object[] args) {
            var device = at(args);
            return device == null ? 0 : device.signal(((Enum<?>) args[3]).ordinal());
        }
        @Override public int getDirectSignal(Object block, Object[] args) {
            var device = at(args);
            return device == null ? 0 : device.directSignal(((Enum<?>) args[3]).ordinal());
        }
    }

    public static final class Hourglass extends SignalDevice implements WorldlyContainerHolder {
        private Hourglass(BlockDefinition block, Property<Boolean> wet) {
            super(block, wet, HourglassController::new);
        }
        @Override public Object getContainer(Object block, Object[] args) {
            return at(args) instanceof HourglassController timer ? timer.container : null;
        }
    }
}
