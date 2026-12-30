package net.bailanya.cebotania.block;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Tameable;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/** Effects already cast continue independently of the rod and its avatar. */
public final class AvatarEffects {
    private final List<Cast> active = new ArrayList<>();

    void flame(Block block) {
        active.add(new Flame(block.getLocation().add(.5, 0, .5)));
    }

    boolean missile(Block block) {
        var random = ThreadLocalRandom.current();
        var origin = block.getLocation().add(.45 + random.nextDouble(), 2.45 + random.nextDouble(), random.nextDouble() - .05);
        var missile = new Missile(origin);
        if (!missile.findTarget()) return false;
        active.add(missile);
        return true;
    }

    public void tick() {
        active.removeIf(cast -> !cast.at.isWorldLoaded() || !cast.at.isChunkLoaded() || !cast.tick());
    }

    public void clear() { active.clear(); }

    private abstract static class Cast {
        final Location at;
        int age;
        Cast(Location at) { this.at = at; }
        abstract boolean tick();
    }

    private static final class Flame extends Cast {
        Flame(Location at) { super(at); }

        @Override boolean tick() {
            var world = at.getWorld();
            age++;
            for (int i = 0; i < 8; i++) {
                double angle = (age * .04 + i * Math.PI / 4) % (Math.PI * 2);
                if (angle > age * Math.PI / 45) continue;
                world.spawnParticle(Particle.FLAME, at.getX() + 5 * Math.cos(angle), at.getY() + .1,
                        at.getZ() + 5 * Math.sin(angle), 1, .04, .05, .04, .015);
            }
            if (age > 45) {
                for (var entity : world.getNearbyLivingEntities(at, 5, 5, 5)) {
                    var pos = entity.getLocation();
                    double x = pos.getX() - at.getX(), z = pos.getZ() - at.getZ();
                    if (x * x + z * z <= 25 && entity.getFireTicks() < 80) entity.setFireTicks(80);
                }
            }
            return age < 300;
        }
    }

    private static final class Missile extends Cast {
        LivingEntity target;
        Missile(Location at) { super(at); }

        boolean findTarget() {
            if (target != null && target.isValid() && !target.isDead() && target.getWorld().equals(at.getWorld())) return true;
            var candidates = new ArrayList<>(at.getWorld().getNearbyLivingEntities(at, 12, 12, 12,
                    e -> e instanceof Enemy && !e.isDead() && !e.isInvulnerable()
                            && !(e instanceof Tameable pet && pet.isTamed())));
            if (candidates.isEmpty()) return false;
            target = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
            return true;
        }

        @Override boolean tick() {
            if (++age > 40 || !findTarget()) return false;
            var bounds = target.getBoundingBox();
            if (bounds.overlaps(BoundingBox.of(at, .5, .5, .5))) {
                target.damage(7);
                at.getWorld().spawnParticle(Particle.CRIT, at, 12, .2, .2, .2, .1);
                return false;
            }
            var velocity = bounds.getCenter().subtract(at.toVector()).normalize().multiply(.6);
            if (age < 10) velocity.setY(Math.abs(velocity.getY()));
            at.add(velocity);
            at.getWorld().spawnParticle(Particle.END_ROD, at, 2, .05, .05, .05, 0);
            return true;
        }
    }

    static void highlight(Block origin) {
        var world = origin.getWorld();
        if (world.getNearbyPlayers(origin.getLocation(), 64).isEmpty()) return;
        var colors = new EnumMap<Material, Particle.DustOptions>(Material.class);
        int seed = (origin.getZ() * 31 + origin.getY()) * 31 + origin.getX();
        int low = Math.max(world.getMinHeight(), origin.getY() - 18);
        int high = Math.min(world.getMaxHeight() - 1, origin.getY() + 18);
        for (int x = origin.getX() - 18; x <= origin.getX() + 18; x++) {
            for (int z = origin.getZ() - 18; z <= origin.getZ() + 18; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int y = low; y <= high; y++) {
                    Material type = world.getBlockAt(x, y, z).getType();
                    if (!type.name().endsWith("_ORE") && type != Material.ANCIENT_DEBRIS) continue;
                    var color = colors.computeIfAbsent(type, key -> {
                        var random = new Random(key.getKey().hashCode() ^ seed);
                        return new Particle.DustOptions(Color.fromRGB(random.nextInt(1 << 24)), 1);
                    });
                    world.spawnParticle(Particle.DUST, x + .5, y + .5, z + .5, 1, .2, .2, .2, 0, color, true);
                }
            }
        }
    }
}
