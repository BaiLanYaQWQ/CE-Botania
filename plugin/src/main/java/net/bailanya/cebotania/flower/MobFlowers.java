package net.bailanya.cebotania.flower;

import org.bukkit.GameEvent;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Shulker;
import org.bukkit.entity.Slime;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;

public final class MobFlowers implements Listener {
    private static final NamespacedKey SLIME_CHUNK = new NamespacedKey("cebotania", "slime_chunk_spawned");

    // A moved slime retains its origin. Splits, spawners, eggs and summons never acquire this mark.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void naturalSpawn(CreatureSpawnEvent event) {
        if (event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.NATURAL
                && event.getEntity() instanceof Slime slime && slime.getChunk().isSlimeChunk()) {
            slime.getPersistentDataContainer().set(SLIME_CHUNK, PersistentDataType.BYTE, (byte) 1);
        }
    }

    public static long eatSlime(Block flower, long base) {
        var world = flower.getWorld();
        var center = flower.getLocation().toCenterLocation();
        // Inflate the whole block by two, testing entity bounding boxes rather than their feet.
        for (var slime : world.getNearbyEntitiesByType(Slime.class, center, 2.5)) {
            if (!slime.isValid() || slime.isDead()
                    || !slime.getPersistentDataContainer().has(SLIME_CHUNK, PersistentDataType.BYTE)) continue;
            int size = Math.min(4, slime.getSize());
            var at = slime.getBoundingBox().getCenter().toLocation(world);
            slime.remove();
            world.playSound(at, size > 1 ? Sound.ENTITY_SLIME_SQUISH : Sound.ENTITY_SLIME_SQUISH_SMALL,
                    SoundCategory.BLOCKS, 1f, 1f);
            world.spawnParticle(Particle.ITEM_SLIME, at, 8 << size, size * .18, size * .1, size * .18, .015);
            return base << size;
        }
        return 0;
    }

    public static boolean eatShulker(Block flower) {
        var world = flower.getWorld();
        var center = flower.getLocation().toCenterLocation();
        for (var shulker : world.getNearbyEntitiesByType(Shulker.class, center, 8.5)) {
            if (!shulker.isValid() || shulker.isDead() || shulker.getLocation().distanceSquared(center) >= 64) continue;
            var target = shulker.getTarget();
            if (!(target instanceof Enemy) || target == shulker || !target.isValid() || target.isDead()
                    || target.getWorld() != world || target.getLocation().distanceSquared(center) >= 64
                    || !target.hasPotionEffect(PotionEffectType.LEVITATION)) continue;
            consume(target);
            consume(shulker);
            world.playSound(center, Sound.ENTITY_SHULKER_DEATH, SoundCategory.BLOCKS, 10, 1);
            world.spawnParticle(Particle.PORTAL, center, 40, 0, 0, 0, .6);
            world.sendGameEvent(null, GameEvent.BLOCK_ACTIVATE, center.toVector());
            return true;
        }
        return false;
    }

    private static void consume(LivingEntity mob) {
        var world = mob.getWorld();
        var at = mob.getLocation();
        double width = mob.getWidth(), height = mob.getHeight();
        mob.remove();
        world.playSound(at, Sound.ENTITY_SHULKER_DEATH, SoundCategory.BLOCKS, 10, 1);
        world.spawnParticle(Particle.EXPLOSION, at.add(0, height / 2, 0), 100, width, height, width, .05);
    }
}
