package net.bailanya.cebotania.relic;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.item.behavior.BlockItem;
import net.momirealms.craftengine.core.item.behavior.ItemBehavior;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockHitResult;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.Vector;

import java.lang.reflect.Method;
import java.lang.reflect.Field;
import java.lang.reflect.Constructor;

/** Relic interactions use the same native block actions and Bukkit events as player input. */
public final class RelicBlockActions {
    private static final Access ACCESS = resolve();

    private RelicBlockActions() {}

    public static boolean mayInteract(Player player, Block block) {
        if (block.getY() < block.getWorld().getMinHeight() || block.getY() >= block.getWorld().getMaxHeight()
                || !block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)
                || !block.getWorld().getWorldBorder().isInside(block.getLocation().add(0.5, 0, 0.5))) return false;
        try {
            Object handle = ACCESS.handle().invoke(player);
            return (boolean) ACCESS.mayInteract().invoke(ACCESS.level().invoke(handle), handle, position(block));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot check native block protection", failure);
        }
    }

    public static boolean useOn(Player player, EquipmentSlot hand, Block block, BlockFace face, Vector relativeHit) {
        if (!mayInteract(player, block) || !mayInteract(player, block.getRelative(face))) return false;
        var item = player.getInventory().getItem(hand);
        var definition = CraftEngineItems.byItemStack(item);
        if (definition != null && definition.behavior() instanceof BlockItem) {
            return placeCustomBlock(player, hand, block, face, relativeHit, definition.behavior());
        }
        try {
            Object handle = ACCESS.handle().invoke(player);
            Object direction = ACCESS.direction().invoke(null, face.name());
            Object nativeHand = hand == EquipmentSlot.HAND ? ACCESS.mainHand() : ACCESS.offHand();
            Object hit = ACCESS.hit().newInstance(ACCESS.vector().newInstance(block.getX() + relativeHit.getX(),
                    block.getY() + relativeHit.getY(), block.getZ() + relativeHit.getZ()), direction, position(block), false);
            Object held = ACCESS.held().invoke(handle, nativeHand);
            Object result = ACCESS.use().invoke(ACCESS.mode().get(handle), handle, ACCESS.level().invoke(handle), held, nativeHand, hit);
            return (boolean) ACCESS.consumed().invoke(result);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot replay native block interaction", failure);
        }
    }

    private static boolean placeCustomBlock(Player player, EquipmentSlot hand, Block block, BlockFace face,
                                            Vector relativeHit, ItemBehavior behavior) {
        var cePlayer = BukkitAdaptor.adapt(player);
        if (cePlayer == null || cePlayer.hasInteractionInThisTick()) return false;
        cePlayer.setIsSimulatingInteraction(true);
        try {
            var event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, player.getInventory().getItem(hand),
                    block, face, hand, relativeHit);
            event.callEvent();
            if (event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return false;
            var ceHand = hand == EquipmentSlot.HAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            var hit = new BlockHitResult(new Vec3d(block.getX() + relativeHit.getX(), block.getY() + relativeHit.getY(),
                    block.getZ() + relativeHit.getZ()), Direction.valueOf(face.name()),
                    new BlockPos(block.getX(), block.getY(), block.getZ()), false);
            var context = new UseOnContext(BukkitAdaptor.adapt(block.getWorld()), cePlayer, ceHand,
                    cePlayer.getItemInHand(ceHand), hit);
            return behavior.useOnBlock(context).success();
        } finally {
            cePlayer.setIsSimulatingInteraction(false);
        }
    }

    public static boolean isSwinging(Player player) {
        try {
            return (boolean) ACCESS.swinging().invoke(ACCESS.handle().invoke(player));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot read native swing state", failure);
        }
    }

    private static Object position(Block block) throws ReflectiveOperationException {
        return ACCESS.position().newInstance(block.getX(), block.getY(), block.getZ());
    }

    private static Access resolve() {
        try {
            var craft = Class.forName("org.bukkit.craftbukkit.entity.CraftPlayer");
            var player = Class.forName("net.minecraft.server.level.ServerPlayer");
            var entity = Class.forName("net.minecraft.world.entity.Entity");
            var level = Class.forName("net.minecraft.world.level.Level");
            var serverLevel = Class.forName("net.minecraft.server.level.ServerLevel");
            var stack = Class.forName("net.minecraft.world.item.ItemStack");
            var hand = Class.forName("net.minecraft.world.InteractionHand");
            var position = Class.forName("net.minecraft.core.BlockPos");
            var vector = Class.forName("net.minecraft.world.phys.Vec3");
            var direction = Class.forName("net.minecraft.core.Direction");
            var hit = Class.forName("net.minecraft.world.phys.BlockHitResult");
            var result = Class.forName("net.minecraft.world.InteractionResult");
            var mode = player.getField("gameMode");
            return new Access(craft.getMethod("getHandle"), player.getMethod("level"), mode,
                    serverLevel.getMethod("mayInteract", entity, position), player.getMethod("getItemInHand", hand),
                    mode.getType().getMethod("useItemOn", player, level, stack, hand, hit),
                    result.getMethod("consumesAction"), player.getMethod("isSwinging"),
                    position.getConstructor(int.class, int.class, int.class),
                    vector.getConstructor(double.class, double.class, double.class),
                    direction.getMethod("valueOf", String.class),
                    hit.getConstructor(vector, direction, position, boolean.class),
                    hand.getField("MAIN_HAND").get(null), hand.getField("OFF_HAND").get(null));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot resolve native relic block actions", failure);
        }
    }

    private record Access(Method handle, Method level, Field mode, Method mayInteract, Method held, Method use,
                          Method consumed, Method swinging, Constructor<?> position, Constructor<?> vector,
                          Method direction, Constructor<?> hit, Object mainHand, Object offHand) {}
}
