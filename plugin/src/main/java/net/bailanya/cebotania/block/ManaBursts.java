package net.bailanya.cebotania.block;

import net.bailanya.cebotania.bauble.TinyPlanet;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.kyori.adventure.text.Component;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.entity.TextDisplay;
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
            var burst = iterator.next();
            if (!burst.tick(planets)) {
                burst.removeWisp();
                iterator.remove();
            }
        }
    }

    public void clear() {
        active.values().forEach(Burst::removeWisp);
        active.clear();
    }

    static DeviceController trigger(BlockEntity entity) {
        if (entity == null) return null;
        var timer = entity.controller.get(HourglassController.class, 0);
        if (timer != null) return timer;
        var drum = entity.controller.get(DrumController.class, 0);
        return drum != null ? drum : entity.controller.get(AnimatedTorchController.class, 0);
    }

    static ManaReceiver receiver(BlockEntity entity) {
        if (entity == null) return null;
        var router = entity.controller.get(ManaRouterController.class, 0);
        if (router != null) return router;
        var pool = entity.controller.get(ManaPoolController.class, 0);
        if (pool != null) return pool;
        var brewery = entity.controller.get(BreweryController.class, 0);
        if (brewery != null) return brewery;
        var imbuer = entity.controller.get(LifeImbuerController.class, 0);
        if (imbuer != null) return imbuer;
        var avatar = entity.controller.get(AvatarController.class, 0);
        if (avatar != null) return avatar;
        return entity.controller.get(RunicAltarController.class, 0);
    }

    static boolean blocks(Block block, Location start, Vector direction, double length) {
        return !block.isPassable() && !Tag.LEAVES.isTagged(block.getType())
                && block.rayTrace(start, direction, length, FluidCollisionMode.NEVER) != null;
    }

    private record Hit(ManaReceiver receiver) {}
    private static final Hit BLOCKED = new Hit(null);

    static ManaReceiver probe(CEWorld storage, BlockPos source, Location start, Vector direction, int range) {
        var hit = trace(storage, source, start, direction, range, null);
        return hit == null ? null : hit.receiver;
    }

    // On an exact grid boundary the starting voxel is the one *ahead* of the ray.
    // Otherwise a westbound 0.25-block shot re-enters its own spreader at the start of tick 3.
    private static int initialCell(double start, double delta) {
        int cell = (int) Math.floor(start);
        return delta < 0 && start == cell ? cell - 1 : cell;
    }

    private static double firstBoundary(int cell, double start, double delta) {
        if (delta == 0) return Double.POSITIVE_INFINITY;
        return (cell + (delta > 0 ? 1 : 0) - start) / delta;
    }

    // Walk exactly the same voxels for aim previews and live bursts, including oblique angles.
    // The preview must never trip a detector, consume mana or force a chunk to load.
    private static Hit trace(CEWorld storage, BlockPos source, Location start, Vector direction,
                             double length, Burst flight) {
        World world = start.getWorld();
        double dx = direction.getX(), dy = direction.getY(), dz = direction.getZ();
        int x = initialCell(start.getX(), dx), y = initialCell(start.getY(), dy), z = initialCell(start.getZ(), dz);
        double tx = firstBoundary(x, start.getX(), dx), ty = firstBoundary(y, start.getY(), dy);
        double tz = firstBoundary(z, start.getZ(), dz);
        while (true) {
            if (y < world.getMinHeight() || y >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) {
                return BLOCKED;
            }
            var pos = new BlockPos(x, y, z);
            if (!pos.equals(source) || flight != null && flight.leftSource) {
                var entity = storage.getBlockEntityAtIfLoaded(pos);
                var detector = entity == null ? null : entity.controller.get(ManaDetectorController.class, 0);
                if (flight != null) {
                    flight.leftSource = true;
                    // An ordinary burst spends five ticks inside a detector. Trigger once per entry.
                    if (detector != null && detector != flight.inside) detector.onBurst();
                    flight.inside = detector;
                }
                if (detector == null) {
                    var trigger = trigger(entity);
                    if (trigger != null) {
                        if (flight != null) trigger.onBurst();
                        return BLOCKED;
                    }
                    var receiver = receiver(entity);
                    if (receiver == null) receiver = SpreaderController.at(storage, pos);
                    if (receiver != null) return new Hit(receiver);
                    if (blocks(world.getBlockAt(x, y, z), start, direction, length)) return BLOCKED;
                }
            }
            double next = Math.min(tx, Math.min(ty, tz));
            if (next > length) return null;
            if (tx <= next + 1e-10) { x += dx > 0 ? 1 : -1; tx += Math.abs(1 / dx); }
            if (ty <= next + 1e-10) { y += dy > 0 ? 1 : -1; ty += Math.abs(1 / dy); }
            if (tz <= next + 1e-10) { z += dz > 0 ? 1 : -1; tz += Math.abs(1 / dz); }
        }
    }

    private record Source(UUID world, BlockPos pos) {}

    private static final class Burst {
        private final BlockPos source;
        private final SpreaderController.Variant variant;
        private final Location position;
        private Vector velocity;
        private final long startingMana;
        private static final float[] DIAMETERS = {.24f, .155f, .095f};
        private static final int[] OPACITY = {165, 96, 48};
        private final TextDisplay[] wisps = new TextDisplay[DIAMETERS.length];
        private final Component sprite;
        private long mana;
        private int age;
        private int orbit;
        private boolean leftSource;
        private ManaDetectorController inside;

        private Burst(Location position, BlockPos source, Vector velocity, SpreaderController.Variant variant, long mana) {
            this.position = position;
            this.source = source;
            this.velocity = velocity;
            this.variant = variant;
            this.mana = mana;
            this.startingMana = mana;
            int rgb = switch (variant) {
                case MANA, GAIA -> 0x20FF20;
                case REDSTONE -> 0xFF2020;
                case ELVEN -> 0xFF45C4;
            };
            sprite = ManaSprite.glyph(ManaSprite.WISP, rgb);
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
            showWisp(length);
            return true;
        }

        // Sample the last movement segment. The tail cannot cross a wall or run behind the source.
        private void showWisp(double length) {
            var at = position.clone();
            var step = velocity.clone().multiply(length > 1e-7 ? Math.min(.1 / length, .5) : 0);
            for (int i = 0; i < wisps.length; i++) {
                var wisp = wisps[i];
                if (i > 0) at.subtract(step);
                if (wisp == null || !wisp.isValid()) {
                    wisps[i] = ManaSprite.spawn(at, sprite, OPACITY[i], diameter(i));
                } else {
                    if (mana != startingMana) ManaSprite.resize(wisp, diameter(i), 0);
                    wisp.teleport(at);
                }
            }
        }

        private float diameter(int part) {
            return DIAMETERS[part] * mana / Math.max(1, startingMana);
        }

        private void removeWisp() {
            for (var wisp : wisps) if (wisp != null) wisp.remove();
        }

        private boolean hitsBlock(double length) {
            var world = position.getWorld();
            var storage = BukkitAdaptor.adapt(world).storageWorld();
            if (storage == null) return true;
            var hit = trace(storage, source, position, velocity.clone().normalize(), length, this);
            if (hit == null) return false;
            if (hit.receiver != null) hit.receiver.insert(mana);
            return true;
        }
    }
}
