package net.bailanya.cebotania.listener;

import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftItemStackProxy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Paper's public shear() overload takes no tool and does not dispatch a player shear event. */
final class NativeShearing {
    private static final Method HANDLE, DROPS, SHEAR;
    private static final Object PLAYERS;
    static {
        try {
            var nms = Class.forName("net.minecraft.world.entity.Shearable");
            var level = Class.forName("net.minecraft.server.level.ServerLevel");
            var item = Class.forName("net.minecraft.world.item.ItemStack");
            var sound = Class.forName("net.minecraft.sounds.SoundSource");
            HANDLE = Class.forName("org.bukkit.craftbukkit.entity.CraftEntity").getMethod("getHandle");
            DROPS = nms.getMethod("generateDefaultDrops", level, item);
            SHEAR = nms.getMethod("shear", level, sound, item, List.class);
            PLAYERS = sound.getField("PLAYERS").get(null);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    static boolean shear(Player player, Entity entity, ItemStack stack, EquipmentSlot hand) {
        try {
            var handle = HANDLE.invoke(entity);
            var level = CraftWorldProxy.INSTANCE.getWorld(entity.getWorld());
            var items = CraftItemStackProxy.INSTANCE;
            var tool = items.asNMSCopy(stack);
            var drops = new ArrayList<ItemStack>();
            for (var drop : (List<?>) DROPS.invoke(handle, level, tool)) drops.add(items.asCraftMirror(drop));
            var event = new PlayerShearEntityEvent(player, entity, stack, hand, drops);
            if (!event.callEvent() || !entity.isValid()) return false;
            SHEAR.invoke(handle, level, PLAYERS, tool, event.getDrops().stream().map(items::asNMSCopy).toList());
            return true;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not shear " + entity.getType(), e);
        }
    }
}
