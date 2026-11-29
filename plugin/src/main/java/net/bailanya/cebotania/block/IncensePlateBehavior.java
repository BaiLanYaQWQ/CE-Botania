package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.behavior.WorldlyContainerHolder;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.BlockHitResultProxy;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.GameMode;
import org.bukkit.GameEvent;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

public final class IncensePlateBehavior extends WaterloggedBlockBehavior implements EntityBlock, WorldlyContainerHolder {
    public static final Key KEY = Key.of("botania:incense_plate");
    private int index;

    private IncensePlateBehavior(BlockDefinition block, Property<Boolean> waterlogged) { super(block, waterlogged); }
    public static BlockBehaviorFactory<IncensePlateBehavior> factory() {
        return (block, section) -> new IncensePlateBehavior(block,
                BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class));
    }

    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext ctx, ImmutableBlockState state) {
        state = super.updateStateForPlacement(ctx, state);
        return ImmutableBlockState.with(state, state.<Direction>getProperty("facing"), ctx.getHorizontalDirection().opposite());
    }
    @Override public void initControllerId(int id) { index = id; }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new IncensePlateController(entity);
    }
    @Override public boolean hasAnalogOutputSignal(Object block, Object[] args) { return true; }
    @Override public int getAnalogOutputSignal(Object block, Object[] args) {
        var plate = controller(args[1], args[2]);
        return plate == null ? 0 : plate.signal();
    }
    @Override public Object getContainer(Object block, Object[] args) {
        var plate = controller(args[1], args[2]);
        return plate == null ? null : plate.container;
    }
    private IncensePlateController controller(Object level, Object position) {
        var world = BukkitAdaptor.adapt(LevelProxy.INSTANCE.getWorld(level)).storageWorld();
        var entity = world.getBlockEntityAtIfLoaded(LocationUtils.fromBlockPos(position));
        return entity == null ? null : entity.controller.getAt(IncensePlateController.class, index);
    }
    @Override public void onProjectileHit(Object block, Object[] args) {
        var projectile = args[3];
        if (EntityProxy.INSTANCE.getBukkitEntity(projectile).getFireTicks() <= 0) return;
        var pos = BlockHitResultProxy.INSTANCE.getBlockPos(args[2]);
        var plate = controller(args[0], pos);
        if (plate == null || plate.signal() != 1) return;
        try {
            if (!(boolean) MAY_INTERACT.invoke(projectile, args[0], pos)) return;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot check projectile interaction", e);
        }
        var at = LocationUtils.fromBlockPos(pos);
        plate.ignite(LevelProxy.INSTANCE.getWorld(args[0]).getBlockAt(at.x(), at.y(), at.z()));
    }
    private static final java.lang.reflect.Method MAY_INTERACT;
    static {
        try {
            MAY_INTERACT = Class.forName("net.minecraft.world.entity.projectile.Projectile").getMethod("mayInteract",
                    Class.forName("net.minecraft.server.level.ServerLevel"), Class.forName("net.minecraft.core.BlockPos"));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot resolve projectile interaction on Leaves 26.3", e);
        }
    }
    @Override public InteractionResult useWithoutItem(UseOnContext ctx, ImmutableBlockState state) {
        return useOnBlock(ctx, state);
    }
    @Override public InteractionResult useOnBlock(UseOnContext ctx, ImmutableBlockState state) {
        if (ctx.getPlayer() == null || !(ctx.getPlayer().platformPlayer() instanceof Player player)
                || player.getGameMode() == GameMode.SPECTATOR) return InteractionResult.PASS;
        var pos = ctx.getClickedPos();
        var entity = ctx.getLevel().storageWorld().getBlockEntityAtIfLoaded(pos);
        var plate = entity == null ? null : entity.controller.getAt(IncensePlateController.class, index);
        if (plate == null) return InteractionResult.PASS;
        var block = player.getWorld().getBlockAt(pos.x(), pos.y(), pos.z());
        var inv = player.getInventory();
        var hand = ctx.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        var held = inv.getItem(hand);
        if (plate.placeStick(held)) {
            inv.setItem(hand, held.subtract());
            block.getWorld().sendGameEvent(player, GameEvent.BLOCK_CHANGE, block.getLocation().toVector());
        } else if (plate.signal() == 1) {
            if (held.getType() == Material.FLINT_AND_STEEL || held.getType() == Material.FIRE_CHARGE) {
                plate.ignite(block);
                boolean flint = held.getType() == Material.FLINT_AND_STEEL;
                block.getWorld().playSound(block.getLocation(), flint ? Sound.ITEM_FLINTANDSTEEL_USE : Sound.ITEM_FIRECHARGE_USE, 1, 1);
                if (player.getGameMode() != GameMode.CREATIVE) {
                    if (flint) player.damageItemStack(hand, 1);
                    else inv.setItem(hand, held.subtract());
                }
            } else {
                block.getWorld().sendGameEvent(player, GameEvent.BLOCK_CHANGE, block.getLocation().toVector());
                inv.addItem(plate.withdraw()).values().forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
            }
        } else return InteractionResult.PASS;
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
}
