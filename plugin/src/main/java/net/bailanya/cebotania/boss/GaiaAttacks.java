package net.bailanya.cebotania.boss;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

final class GaiaAttacks {
    private static final Particle.DustOptions WARNING = new Particle.DustOptions(Color.fromRGB(155, 0, 52), 1.1f);
    private static final Particle.DustOptions MISSILE = new Particle.DustOptions(Color.fromRGB(235, 32, 240), 1.4f);
    private final List<Mine> mines = new ArrayList<>();
    private final List<Bolt> bolts = new ArrayList<>();
    private final LivingEntity guardian;

    GaiaAttacks(LivingEntity guardian) { this.guardian = guardian; }

    void placeMines(Location beacon, List<Player> players, int count) {
        var random = ThreadLocalRandom.current();
        for (int i = 0; i < count; i++) {
            int dx = random.nextInt(-10, 10), dz = random.nextInt(-10, 10);
            var spot = beacon.clone().add(dx + 0.5, 0, dz + 0.5);
            spot.setY(players.get(random.nextInt(players.size())).getLocation().getBlockY());
            if (loaded(spot)) mines.add(new Mine(spot));
        }
    }

    void launch(List<Player> players) {
        Location origin = guardian.getLocation().add(0, 2.4, 0);
        var range = BoundingBox.of(origin, 12, 12, 12);
        var candidates = players.stream().filter(p -> !p.isInvulnerable() && !p.getGameMode().isInvulnerable())
                .filter(p -> range.overlaps(p.getBoundingBox())).toList();
        if (candidates.isEmpty()) return;
        Player target = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        bolts.add(new Bolt(origin, target.getLocation().toVector(), target.getUniqueId()));
        origin.getWorld().playSound(origin, Sound.ENTITY_EVOKER_CAST_SPELL, 0.65f, 1.45f);
    }

    void tick(List<Player> players) {
        mines.removeIf(mine -> mine.tick(players));
        bolts.removeIf(bolt -> bolt.tick(players));
    }

    private static boolean loaded(Location at) {
        return at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4);
    }

    private final class Mine {
        private final Location location;
        private int age;

        Mine(Location location) { this.location = location; }

        boolean tick(List<Player> players) {
            if (!loaded(location)) return true;
            var world = location.getWorld();
            if (++age < 55) {
                if (age % 3 == 0) world.spawnParticle(Particle.DUST, location.clone().add(0, 0.07, 0),
                        6, 0.65, 0.025, 0.65, 0, WARNING);
                return false;
            }
            world.spawnParticle(Particle.DUST, location.clone().add(0, 0.6, 0), 25, 0.55, 0.6, 0.55, 0, MISSILE);
            world.playSound(location, Sound.ENTITY_EVOKER_FANGS_ATTACK, 0.8f, 0.8f);
            var zone = BoundingBox.of(location.clone().add(0, 0.05, 0), 2.5, 0.05, 2.5);
            var source = DamageSource.builder(DamageType.INDIRECT_MAGIC)
                    .withCausingEntity(guardian).withDirectEntity(guardian).build();
            for (Player player : players) {
                if (!player.getGameMode().isInvulnerable() && zone.overlaps(player.getBoundingBox())) {
                    player.damage(10, source);
                    if (player.isDead()) continue;
                    player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 25, 0));
                    player.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 120, 2));
                }
            }
            return true;
        }
    }

    private final class Bolt {
        private final Location position;
        private final Vector aim;
        private final UUID target;
        private int age;

        Bolt(Location position, Vector aim, UUID target) {
            this.position = position;
            this.aim = aim;
            this.target = target;
        }

        boolean tick(List<Player> players) {
            if (age > 40 || !loaded(position)) return true;
            Player player = players.stream().filter(p -> p.getUniqueId().equals(target)).findFirst().orElse(null);
            if (player == null || player.getGameMode().isInvulnerable()) return true;
            Vector start = position.toVector();
            Vector delta = aim.clone().subtract(start);
            var box = player.getBoundingBox().expand(0.5);
            if (box.contains(start)) {
                player.damage(12, guardian);
                return true;
            }
            if (delta.lengthSquared() < 1) return true;
            Vector step = delta.normalize().multiply(0.5);
            if (age++ < 10) step.setY(Math.abs(step.getY()));
            if (box.rayTrace(start, step, 0.5) != null) {
                player.damage(12, guardian);
                return true;
            }
            position.add(step);
            if (!loaded(position)) return true;
            position.getWorld().spawnParticle(Particle.DUST, position, 3, 0.08, 0.08, 0.08, 0, MISSILE);
            return false;
        }
    }
}
