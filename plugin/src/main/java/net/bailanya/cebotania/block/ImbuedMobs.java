package net.bailanya.cebotania.block;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import com.destroystokyo.paper.event.server.ServerTickStartEvent;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Mob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Approximate Botania's distance clamp without turning spawned monsters into permanent mobs. */
public final class ImbuedMobs implements Listener {
    private static final NamespacedKey SLOW = new NamespacedKey("cebotania", "slow_despawn");
    private static final NamespacedKey TEMP = new NamespacedKey("cebotania", "distance_guard");
    private final Map<Mob, Integer> idle = new HashMap<>();
    private final Set<Mob> guarded = new HashSet<>();

    private static boolean supplied(SpawnerSpawnEvent event) {
        var source = event.getSpawner();
        if (source == null || source.getType() != Material.SPAWNER) return false;
        var storage = BukkitAdaptor.adapt(source.getWorld()).storageWorld();
        if (storage == null) return false;
        var entity = storage.getBlockEntityAtIfLoaded(new BlockPos(source.getX(), source.getY() + 1, source.getZ()), false);
        var claw = entity == null ? null : entity.controller.get(LifeImbuerController.class, 0);
        return claw != null && claw.canOperate();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void checkTarget(SpawnerSpawnEvent event) {
        var at = event.getLocation();
        // A cage at the edge may pick a position across the ticking boundary.
        if ((!at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)
                || at.getChunk().getLoadLevel() != org.bukkit.Chunk.LoadLevel.ENTITY_TICKING)
                && supplied(event)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void spawn(SpawnerSpawnEvent event) {
        if (event.getEntity() instanceof Mob mob && supplied(event)) {
            mob.getPersistentDataContainer().set(SLOW, PersistentDataType.BOOLEAN, true);
        }
    }

    @EventHandler public void add(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof Mob mob && mob.getPersistentDataContainer().has(SLOW)) {
            // A chunk may have been saved between the two tick hooks.
            restore(mob);
            idle.put(mob, 0);
        }
    }

    @EventHandler public void remove(EntityRemoveFromWorldEvent event) {
        if (event.getEntity() instanceof Mob mob) {
            idle.remove(mob);
            if (guarded.remove(mob)) restore(mob);
        }
    }

    @EventHandler public void before(ServerTickStartEvent event) {
        for (var entry : idle.entrySet()) {
            var mob = entry.getKey();
            if (!mob.isValid() || !mob.getRemoveWhenFarAway()) continue;
            var here = mob.getLocation();
            double distance = Double.POSITIVE_INFINITY;
            for (var player : mob.getWorld().getPlayers()) {
                if (player.getAffectsSpawning() && !player.isDead() && player.getGameMode() != org.bukkit.GameMode.SPECTATOR) {
                    distance = Math.min(distance, player.getLocation().distanceSquared(here));
                }
            }
            int ticks = distance < 32 * 32 ? 0 : entry.getValue() + 1;
            entry.setValue(ticks);
            // Within range (or no player at all), leave the native despawn check alone.
            if (!Double.isFinite(distance) || distance <= 128 * 128
                    || ticks > 600 && ThreadLocalRandom.current().nextInt(800) == 0) continue;
            guarded.add(mob);
            mob.getPersistentDataContainer().set(TEMP, PersistentDataType.BOOLEAN, true);
            mob.setRemoveWhenFarAway(false);
        }
    }

    @EventHandler public void after(ServerTickEndEvent event) {
        guarded.forEach(ImbuedMobs::restore);
        guarded.clear();
    }

    private static void restore(Mob mob) {
        if (!mob.getPersistentDataContainer().has(TEMP)) return;
        mob.getPersistentDataContainer().remove(TEMP);
        if (mob.customName() == null && !mob.isLeashed()) mob.setRemoveWhenFarAway(true);
    }
}
