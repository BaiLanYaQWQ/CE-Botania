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
        BlockBehaviors.register(BifrostBehavior.KEY, (block, section) -> new BifrostBehavior(block));
        BlockBehaviors.register(Key.of("botania:hourglass"), (block, section) ->
                new Hourglass(block, BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class)));
        BlockBehaviors.register(Key.of("botania:avatar"), (block, section) ->
                new DeviceBehavior(block, BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class),
                        AvatarController::new));
        BlockBehaviors.register(Key.of("botania:animated_torch"), (block, section) ->
                new SignalDevice(block, BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class),
                        AnimatedTorchController::new));
    }

    public static void showWandStatus(Player player) {
        var inventory = player.getInventory();
        if (!BotaniaItems.isAny(inventory.getItemInMainHand(), BotaniaItems.WAND)
                && !BotaniaItems.isAny(inventory.getItemInOffHand(), BotaniaItems.WAND)) return;
        var block = player.getTargetBlockExact(8);
        if (block == null) return;
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null || state.isEmpty()) return;
        var behavior = state.behavior().getFirst(DeviceBehavior.class);
        if (behavior == null) return;
        var world = BukkitAdaptor.adapt(block.getWorld()).storageWorld();
        if (world == null) return;
        var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        var device = behavior.controller(world.getBlockEntityAtIfLoaded(pos));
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
        if (ctx.getPlayer() == null || !(ctx.getPlayer().platformPlayer() instanceof Player player)
                || player.getGameMode() == GameMode.SPECTATOR) return InteractionResult.PASS;
        var device = controller(ctx.getLevel().storageWorld().getBlockEntityAtIfLoaded(ctx.getClickedPos()));
        var hand = ctx.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        return device != null && device.interact(player, hand, player.getInventory().getItem(hand))
                ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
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
