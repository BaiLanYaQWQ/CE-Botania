package net.bailanya.cebotania.flower;

import net.bailanya.cebotania.CeBotaniaPlugin;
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

    // 自然生成按根实体所在区块判定，移动和下车不清除来源。
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void naturalSpawn(CreatureSpawnEvent event) {
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL) return;
        org.bukkit.entity.Entity root = event.getEntity();
        if (!(root instanceof Slime) && root.isEmpty()) return;
        while (root.getVehicle() != null) root = root.getVehicle();
        if (!root.getChunk().isSlimeChunk()) return;
        var pending = new java.util.ArrayDeque<org.bukkit.entity.Entity>();
        pending.add(root);
        while (!pending.isEmpty()) {
            var entity = pending.removeFirst();
            if (entity instanceof Slime slime) {
                slime.getPersistentDataContainer().set(SLIME_CHUNK, PersistentDataType.BYTE, (byte) 1);
            }
            pending.addAll(entity.getPassengers());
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
            var at = slime.getLocation();
            boolean audible = !slime.isSilent();
            slime.remove();
            if (audible) world.playSound(at, size > 1 ? Sound.ENTITY_SLIME_SQUISH : Sound.ENTITY_SLIME_SQUISH_SMALL,
                    SoundCategory.HOSTILE, 1f, .02f);
            world.spawnParticle(Particle.ITEM_SLIME, at.add(0, size * .1875, 0), 8 << size,
                    size * .26, size * .12, size * .26, 0);
            if (CeBotaniaPlugin.getPlugin(CeBotaniaPlugin.class).getConfig()
                    .getBoolean("flowers.narslimmus.garden_of_glass", false)) base /= 4;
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
            if (!(target instanceof Enemy) || !target.isValid() || target.isDead()
                    || target.getWorld() != world || target.getLocation().distanceSquared(center) >= 64
                    || !target.hasPotionEffect(PotionEffectType.LEVITATION)) continue;
            target.remove();
            if (target != shulker) shulker.remove();
            world.playSound(center, Sound.ENTITY_SHULKER_DEATH, SoundCategory.BLOCKS, 10, .1f);
            effects(target);
            effects(shulker);
            world.spawnParticle(Particle.PORTAL, center, 40, 0, 0, 0, .6);
            world.sendGameEvent(null, GameEvent.BLOCK_ACTIVATE, center.toVector());
            return true;
        }
        return false;
    }

    private static void effects(LivingEntity mob) {
        var world = mob.getWorld();
        var at = mob.getLocation();
        double width = mob.getWidth(), height = mob.getHeight();
        world.playSound(at, Sound.ENTITY_SHULKER_DEATH, SoundCategory.BLOCKS, 10, .1f);
        world.spawnParticle(Particle.EXPLOSION, at.add(0, height / 2, 0), 100, width, height, width, .05);
    }
}
