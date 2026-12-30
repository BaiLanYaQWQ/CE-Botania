package net.bailanya.cebotania.block;

import net.bailanya.cebotania.bauble.TinyPlanet;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Mana that has left a spreader but has not hit a receiver yet. */
public final class ManaBursts {
    private final Map<Source, Burst> active = new LinkedHashMap<>();

    boolean inFlight(World world, BlockPos source) {
        return active.containsKey(new Source(world.getUID(), source));
    }

    public boolean launch(Location start, BlockPos source, Vector direction, SpreaderController.Variant variant, long mana) {
        var key = new Source(start.getWorld().getUID(), source);
        if (active.containsKey(key)) return false;
        active.put(key, new Burst(start, source, direction.multiply(0.2 * variant.speed), variant, mana));
        return true;
    }

    public void tick(List<Location> planets) {
        var iterator = active.values().iterator();
        while (iterator.hasNext()) {
            if (!iterator.next().tick(planets)) iterator.remove();
        }
    }

    public void clear() {
        active.clear();
    }

    static DeviceController trigger(BlockEntity entity) {
        if (entity == null) return null;
        var timer = entity.controller.get(HourglassController.class, 0);
        return timer != null ? timer : entity.controller.get(AnimatedTorchController.class, 0);
    }

    static ManaBlockController receiver(BlockEntity entity) {
        if (entity == null) return null;
        var pool = entity.controller.get(ManaPoolController.class, 0);
        if (pool != null) return pool;
        var brewery = entity.controller.get(BreweryController.class, 0);
        if (brewery != null) return brewery;
        var avatar = entity.controller.get(AvatarController.class, 0);
        if (avatar != null) return avatar;
        var altar = entity.controller.get(RunicAltarController.class, 0);
        return altar != null ? altar : entity.controller.get(SpreaderController.class, 0);
    }

    static boolean blocks(Block block, Location start, Vector direction, double length) {
        return !block.isPassable() && !Tag.LEAVES.isTagged(block.getType())
                && block.rayTrace(start, direction, length, FluidCollisionMode.NEVER) != null;
    }

    private record Source(UUID world, BlockPos pos) {}

    private static final class Burst {
        private final BlockPos source;
        private final SpreaderController.Variant variant;
        private final Location position;
        private Vector velocity;
        private long mana;
        private int age;
        private int orbit;
        private boolean leftSource;

        private Burst(Location position, BlockPos source, Vector velocity, SpreaderController.Variant variant, long mana) {
            this.position = position;
            this.source = source;
            this.velocity = velocity;
            this.variant = variant;
            this.mana = mana;
        }

        private boolean tick(List<Location> planets) {
            for (var planet : planets) {
                if (TinyPlanet.inRange(planet, position)) {
                    velocity = TinyPlanet.target(planet, orbit++).subtract(position.toVector());
                }
            }
            int lossDelay = variant.preLossTicks * (orbit == 0 ? 1 : 3);
            if (++age >= lossDelay && (mana -= variant.lossPerTick) <= 0) return false;
            double length = velocity.length();
            if (length > 1e-7 && hitsBlock(length)) return false;
            position.add(velocity);
            position.getWorld().spawnParticle(Particle.END_ROD, position, 1, 0, 0, 0, 0);
            return true;
        }

        private boolean hitsBlock(double length) {
            var world = position.getWorld();
            var storage = BukkitAdaptor.adapt(world).storageWorld();
            if (storage == null) return true;
            var direction = velocity.clone().normalize();
            int steps = Math.max(1, (int) Math.ceil(length * 4));
            var point = position.clone();
            Block previous = null;
            for (int step = 0; step <= steps; step++) {
                int x = point.getBlockX();
                int y = point.getBlockY();
                int z = point.getBlockZ();
                if (y < world.getMinHeight() || y >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) return true;
                var pos = new BlockPos(x, y, z);
                if (!pos.equals(source)) leftSource = true;
                if (leftSource) {
                    var block = world.getBlockAt(x, y, z);
                    if (!block.equals(previous)) {
                        var entity = storage.getBlockEntityAtIfLoaded(pos);
                        var trigger = trigger(entity);
                        if (trigger != null) {
                            trigger.onBurst();
                            return true;
                        }
                        var receiver = receiver(entity);
                        if (receiver != null) {
                            receiver.insert(mana);
                            return true;
                        }
                        if (blocks(block, position, direction, length)) return true;
                        previous = block;
                    }
                }
                point.add(velocity.getX() / steps, velocity.getY() / steps, velocity.getZ() / steps);
            }
            return false;
        }
    }
}
