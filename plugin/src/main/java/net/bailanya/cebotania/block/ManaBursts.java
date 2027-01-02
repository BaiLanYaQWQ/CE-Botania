package net.bailanya.cebotania.block;

import net.bailanya.cebotania.bauble.TinyPlanet;
import net.bailanya.cebotania.block.lens.Lens;
import net.bailanya.cebotania.block.lens.LensBlocks;
import net.bailanya.cebotania.block.lens.LensEntities;
import net.bailanya.cebotania.block.lens.LensStack;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.kyori.adventure.text.Component;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.entity.TextDisplay;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 已离开发射器、尚未结算的魔力束。 */
public final class ManaBursts {
    private final Map<Source, Burst> active = new LinkedHashMap<>();

    boolean inFlight(World world, BlockPos source) {
        return active.containsKey(new Source(world.getUID(), source));
    }

    public boolean launch(Location start, BlockPos source, Vector direction, SpreaderController.Variant variant, long mana) {
        var key = new Source(start.getWorld().getUID(), source);
        if (mana <= 0 || active.containsKey(key)) return false;
        active.put(key, new Burst(start, source, direction, variant, mana, false));
        return true;
    }

    public void tick(List<Location> planets) {
        var iterator = active.values().iterator();
        while (iterator.hasNext()) {
            var burst = iterator.next();
            try {
                if (burst.tick(planets, active.values())) continue;
            } catch (RuntimeException failure) {
                // 外部事件或实体生成失败时只结束当前束，不能让整个逐刻任务停摆或重放碰撞。
                org.bukkit.Bukkit.getLogger().log(java.util.logging.Level.WARNING, "魔力束结算失败：" + burst.source, failure);
            }
            burst.removeWisp();
            iterator.remove();
        }
    }

    public void clear() {
        active.values().forEach(Burst::removeWisp);
        active.clear();
    }

    static DeviceController trigger(BlockEntity entity) {
        if (entity == null) return null;
        var prism = entity.controller.get(ManaPrismController.class, 0);
        if (prism != null) return prism;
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
        var enchanter = entity.controller.get(ManaEnchanterController.class, 0);
        if (enchanter != null && enchanter.capacity() > 0) return enchanter;
        return entity.controller.get(RunicAltarController.class, 0);
    }

    private static RayTraceResult blockHit(Block block, Location start, Vector direction, double length) {
        if (block.isPassable() || Tag.LEAVES.isTagged(block.getType())) return null;
        return block.rayTrace(start, direction, length, FluidCollisionMode.NEVER);
    }

    static boolean blocks(Block block, Location start, Vector direction, double length) {
        return blockHit(block, start, direction, length) != null;
    }

    private record Hit(ManaReceiver receiver) {}
    private static final Hit BLOCKED = new Hit(null);
    private static final Hit SIMULATE = new Hit(null);
    private static final Hit REFLECTED = new Hit(null);

    static ManaReceiver probe(CEWorld storage, BlockPos source, Location start, Vector direction, int range) {
        var hit = trace(storage, source, start, direction, range, null);
        if (hit != SIMULATE) return hit == null ? null : hit.receiver;
        // 没有有效棱镜时沿用单次直线探测；只有路径或衰减可能变化才逐刻模拟。
        var emitter = SpreaderController.at(storage, source);
        var variant = emitter == null ? SpreaderController.Variant.MANA : emitter.variant();
        long mana = emitter == null || emitter.mana() <= 0 ? variant.burst : Math.min(emitter.mana(), variant.burst);
        var preview = new Burst(start, source, direction, variant, mana, true);
        for (int tick = 0; tick < 256 && range - preview.distance > 1e-7; tick++) {
            if (!preview.advance(storage, Math.min(preview.velocity.length(), range - preview.distance), List.of())) break;
        }
        // 发射器会把实发量压到目标余量；若连沿程费用都不够，就不要发出必然落空的束。
        return preview.target != null && preview.target.room() > mana - preview.mana ? preview.target : null;
    }

    // 恰在格线上的负向射线从前一格起算，避免向西的束在第三刻重入发射器。
    private static int initialCell(double start, double delta) {
        int cell = (int) Math.floor(start);
        return delta < 0 && start == cell ? cell - 1 : cell;
    }

    private static double firstBoundary(int cell, double start, double delta) {
        if (delta == 0) return Double.POSITIVE_INFINITY;
        return (cell + (delta > 0 ? 1 : 0) - start) / delta;
    }

    // 棱镜和闪光都没有实体碰撞，不能依赖载体的原版碰撞箱。
    private static boolean intersects(BlockPos pos, boolean prism, Location start, Vector direction, double length) {
        var box = new BoundingBox(pos.x() + .25, pos.y() + (prism ? 0 : .25), pos.z() + .25,
                pos.x() + .75, pos.y() + (prism ? 1 : .75), pos.z() + .75);
        var origin = start.toVector();
        return box.contains(origin) || box.rayTrace(origin, direction, length) != null;
    }

    private static ManaReceiver receiverAt(CEWorld storage, BlockPos pos, BlockEntity entity) {
        var receiver = receiver(entity);
        return receiver != null ? receiver : SpreaderController.at(storage, pos);
    }

    // 实束和预览走同一条格线；每段在进入下一格前处理穿透，不能跳过高速束沿途的第二个方块。
    private static Hit trace(CEWorld storage, BlockPos source, Location start, Vector direction,
                             double length, Burst flight) {
        World world = start.getWorld();
        double dx = direction.getX(), dy = direction.getY(), dz = direction.getZ();
        int x = initialCell(start.getX(), dx), y = initialCell(start.getY(), dy), z = initialCell(start.getZ(), dz);
        double tx = firstBoundary(x, start.getX(), dx), ty = firstBoundary(y, start.getY(), dy);
        double tz = firstBoundary(z, start.getZ(), dz);
        double entry = 0;
        while (true) {
            if (y < world.getMinHeight() || y >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) {
                return BLOCKED;
            }
            var pos = new BlockPos(x, y, z);
            double next = Math.min(tx, Math.min(ty, tz));
            if (!pos.equals(source) || flight != null && flight.leftSource) {
                var entity = storage.getBlockEntityAtIfLoaded(pos);
                var detector = entity == null ? null : entity.controller.get(ManaDetectorController.class, 0);
                var trigger = trigger(entity);
                var prism = trigger instanceof ManaPrismController p ? p : null;
                if (flight != null) {
                    flight.leftSource = true;
                    if (detector != null && detector != flight.inside && !flight.preview) detector.onBurst();
                    flight.inside = detector;
                    if (prism != flight.prism) flight.prism = null;
                    if (!pos.equals(flight.lastCollision)) flight.lastCollision = null;
                }
                if (prism != null) {
                    if ((flight == null || flight.prism != prism) && intersects(pos, true, start, direction, length)) {
                        if (flight == null) {
                            if (prism.effect() != LensStack.EMPTY && !prism.powered()) return SIMULATE;
                        } else {
                            flight.prism = prism;
                            // 上游仅在未供电时写入；供电时连上一个棱镜的颜色和重力也保留。
                            if (!prism.powered()) flight.apply(prism.effect());
                        }
                    }
                } else if (detector == null) {
                    if (trigger != null) {
                        if (flight != null && !flight.preview) trigger.onBurst();
                        return BLOCKED;
                    }
                    var receiver = receiverAt(storage, pos, entity);
                    if (receiver != null) return new Hit(receiver);
                    var flame = entity == null ? null : entity.controller.get(ManaFlameController.class, 0);
                    if (flame != null) {
                        if (flight != null && flight.lenses.has(Lens.LIGHT) && intersects(pos, false, start, direction, length)) {
                            if (!flight.preview && LensBlocks.mayChange(flame.block())) flame.extinguish();
                            return BLOCKED;
                        }
                    } else if (flight == null || flight.lastCollision == null) {
                        var block = world.getBlockAt(x, y, z);
                        if (flight == null || flight.lenses == LensStack.EMPTY) {
                            if (blocks(block, start, direction, length)) return BLOCKED;
                        } else {
                            boolean portal = flight.lenses.has(Lens.FIRE) && block.getType() == Material.NETHER_PORTAL;
                            var hit = portal ? BoundingBox.of(block).rayTrace(start.toVector(), direction, length)
                                    : blockHit(block, start, direction, length);
                            if (hit != null) {
                                flight.lastCollision = pos;
                                var result = flight.collide(storage, block, hit);
                                if (result != null) return result;
                            }
                        }
                    }
                }
                if (flight != null && !flight.preview && flight.collideEntities(start, direction, entry, Math.min(next, length))) {
                    return BLOCKED;
                }
            }
            if (next > length) return null;
            entry = next;
            if (tx <= next + 1e-10) { x += dx > 0 ? 1 : -1; tx += Math.abs(1 / dx); }
            if (ty <= next + 1e-10) { y += dy > 0 ? 1 : -1; ty += Math.abs(1 / dy); }
            if (tz <= next + 1e-10) { z += dz > 0 ? 1 : -1; tz += Math.abs(1 / dz); }
        }
    }

    private record Source(UUID world, BlockPos pos) {}

    private static final class Burst {
        private final BlockPos source;
        private final Location position;
        private Vector velocity;
        private final Lens.Properties properties;
        private LensStack lenses = LensStack.EMPTY;
        private final boolean preview;
        private ManaReceiver target;
        private double distance;
        private float accumulatedLoss;
        private static final float[] DIAMETERS = {.24f, .155f, .095f};
        private static final int[] OPACITY = {165, 96, 48};
        private final TextDisplay[] wisps = new TextDisplay[DIAMETERS.length];
        private Component sprite;
        private int spriteColor = -1;
        private long mana;
        private int age;
        private int orbit;
        private boolean leftSource;
        private ManaDetectorController inside;
        private ManaPrismController prism;
        private BlockPos lastCollision;
        private BlockPos magnet;
        private BlockPos searched;
        private boolean modified;

        private Burst(Location position, BlockPos source, Vector direction, SpreaderController.Variant variant,
                      long mana, boolean preview) {
            this.position = position.clone();
            this.source = source;
            this.velocity = direction.clone().multiply(.2 * variant.speed);
            this.mana = mana;
            this.preview = preview;
            int rgb = switch (variant) {
                case MANA, GAIA -> 0x20FF20;
                case REDSTONE -> 0xFF2020;
                case ELVEN -> 0xFF45C4;
            };
            properties = new Lens.Properties(mana, variant.preLossTicks, variant.lossPerTick, rgb);
        }

        private void apply(LensStack stack) {
            lenses = stack;
            magnet = null;
            searched = null;
            properties.color = 0xffffff;
            properties.gravity = 0;
            float motion = 1;
            for (var part : stack.parts()) {
                modified = true;
                if (part.tint() != null || part.rainbow()) properties.color = part.color(position.getWorld().getGameTime());
                motion *= properties.apply(part.kind());
            }
            velocity.multiply(motion);
            // 串联信使透镜可能指数加速，限制单刻射线长度，避免一次扫描整个世界。
            if (velocity.lengthSquared() > 256) velocity.normalize().multiply(16);
        }

        private boolean tick(List<Location> planets, Iterable<Burst> active) {
            for (var planet : planets) {
                if (TinyPlanet.inRange(planet, position)) {
                    velocity = TinyPlanet.target(planet, orbit++).subtract(position.toVector());
                }
            }
            var storage = BukkitAdaptor.adapt(position.getWorld()).storageWorld();
            return storage != null && advance(storage, velocity.length(), active);
        }

        private boolean losingMana() {
            return age >= (long) properties.delay * (orbit == 0 ? 1 : 3);
        }

        private boolean loseMana() {
            if (losingMana()) {
                accumulatedLoss += properties.loss;
                int loss = (int) accumulatedLoss;
                accumulatedLoss -= loss;
                mana -= loss;
            }
            return mana > 0;
        }

        private boolean advance(CEWorld storage, double length, Iterable<Burst> active) {
            // 保留原有无镜束的临界刻结算；挂镜后按上游先碰撞、更新，再累计小数损耗。
            if (++age > 6000) return false;
            boolean before = !modified && losingMana();
            if (before && !loseMana()) return false;
            var from = position.clone();
            if (length > 1e-7) {
                var step = velocity.clone();
                var direction = velocity.clone().normalize();
                var hit = trace(storage, source, position, direction, length, this);
                if (hit == null) position.add(preview ? direction.multiply(length) : step);
                else if (hit != REFLECTED) {
                    target = hit.receiver;
                    if (target != null && !preview) {
                        // 1.21.1 所有内置透镜均沿用剩余魔力，效率改变的是沿程损耗，不是交付倍率。
                        target.insert(mana);
                        if (lenses.has(Lens.REDIRECT) && target instanceof SpreaderController spreader
                                && !source.equals(spreader.position()) && sourceLoaded()) spreader.aimAt(sourceLocation().getBlock());
                    }
                    return false;
                }
            }
            distance += length;
            if (properties.gravity != 0) velocity.setY(velocity.getY() - properties.gravity);
            for (var part : lenses.parts()) {
                if (part.rainbow()) properties.color = part.color(position.getWorld().getGameTime());
                switch (part.kind()) {
                    case MAGNET -> magnetize(storage);
                    case DAMAGE -> {
                        if (!preview && mana >= 16 && LensEntities.damage(from, position)) mana -= 16;
                    }
                    case INFLUENCE -> {
                        if (!preview) influence(active);
                    }
                    default -> { }
                }
            }
            if (mana <= 0 || !before && !loseMana()) return false;
            if (!preview) showWisp(position.toVector().subtract(from.toVector()));
            return true;
        }

        private boolean sourceLoaded() {
            return position.getWorld().isChunkLoaded(source.x() >> 4, source.z() >> 4);
        }

        private Location sourceLocation() {
            return new Location(position.getWorld(), source.x() + .5, source.y() + .5, source.z() + .5);
        }

        private Location warpDrops(CEWorld storage) {
            if (!lenses.primary(Lens.MINE) || !lenses.has(Lens.WARP) || !sourceLoaded()) return null;
            var spreader = SpreaderController.at(storage, source);
            return spreader == null ? null : sourceLocation().subtract(spreader.aim());
        }

        private Hit collide(CEWorld storage, Block block, RayTraceResult hit) {
            BlockFace face = hit.getHitBlockFace();
            if (face == null || lenses == LensStack.EMPTY || !LensBlocks.loaded(block)) return BLOCKED;
            var point = hit.getHitPosition().toLocation(position.getWorld());
            var adjacent = block.getRelative(face);
            Hit result = BLOCKED;
            boolean mayChange = LensBlocks.mayChange(block);
            for (var part : lenses.parts()) {
                if (!mayChange && part.kind() != Lens.BOUNCE && part.kind() != Lens.PHANTOM && part.kind() != Lens.FIREWORK) continue;
                switch (part.kind()) {
                    case BOUNCE -> {
                        var normal = face.getDirection();
                        velocity.subtract(normal.clone().multiply(2 * velocity.dot(normal)));
                        position.set(point.x(), point.y(), point.z()).add(normal.multiply(1e-6));
                        result = REFLECTED;
                    }
                    case PHANTOM -> {
                        properties.delay = Math.max(0, properties.delay - 4);
                        result = null;
                    }
                    case MINE -> {
                        if (lenses.has(Lens.WARP) && (LensBlocks.relay(block) || block.getType() == Material.PISTON
                                || block.getType() == Material.MOVING_PISTON || block.getType() == Material.PISTON_HEAD)) result = null;
                        else if (mana >= 24 && LensBlocks.bore(block, preview, warpDrops(storage))) {
                            mana -= 24;
                            result = mana > 0 ? null : BLOCKED;
                        }
                    }
                    case LIGHT -> {
                        if (!preview && LensBlocks.loaded(adjacent)) ManaFlameController.place(storage, block, adjacent, properties.color);
                    }
                    case FIRE -> {
                        if (!preview) LensBlocks.ignite(block, block.getType() == Material.NETHER_PORTAL ? block : adjacent);
                    }
                    case FIREWORK -> { if (!preview) LensBlocks.firework(point, properties.color); }
                    case WEIGHT -> { if (!preview) LensBlocks.fall(block); }
                    case PISTON -> {
                        if (lenses.primary(Lens.WARP) && LensBlocks.relay(block)) result = null;
                        else if (!preview) LensBlocks.push(block, face);
                    }
                    case PAINT -> { if (!preview) LensBlocks.paint(block, part); }
                    case EXPLOSIVE, STORM -> {
                        if (part.kind() == Lens.EXPLOSIVE && LensBlocks.relay(block)) continue;
                        if (!preview) {
                            float power = part.kind() == Lens.STORM ? 5 : Math.min(12.8f, mana / 50f);
                            point.getWorld().createExplosion(point, power, false, true);
                        }
                        result = BLOCKED;
                    }
                    default -> { }
                }
            }
            return result;
        }

        private boolean collideEntities(Location start, Vector direction, double entry, double end) {
            if (end <= entry || !lenses.has(Lens.PAINT) && !lenses.has(Lens.REDIRECT)) return false;
            var from = start.clone().add(direction.clone().multiply(entry));
            for (var part : lenses.parts()) {
                if (LensEntities.collide(part, from, direction, end - entry, sourceLoaded() ? sourceLocation() : null)) return true;
            }
            return false;
        }

        private void influence(Iterable<Burst> active) {
            LensEntities.influence(position, velocity);
            var box = BoundingBox.of(position, 3.5, 3.5, 3.5);
            for (var other : active) {
                if (other != this && !other.lenses.primary(Lens.INFLUENCE) && other.position.getWorld() == position.getWorld()
                        && box.contains(other.position.toVector())) other.velocity = velocity.clone();
            }
        }

        private boolean attracts(CEWorld storage, BlockPos pos) {
            var world = position.getWorld();
            if (pos.y() < world.getMinHeight() || pos.y() >= world.getMaxHeight()
                    || !world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) return false;
            double dx = pos.x() - source.x(), dy = pos.y() - source.y(), dz = pos.z() - source.z();
            if (dx * dx + dy * dy + dz * dz <= 9) return false;
            var receiver = receiverAt(storage, pos, storage.getBlockEntityAtIfLoaded(pos));
            return receiver != null && receiver.room() > 0;
        }

        private void magnetize(CEWorld storage) {
            boolean locked = magnet != null && attracts(storage, magnet);
            if (!locked) {
                magnet = null;
                // 同一次只读预览中，留在同格时不用反复扫描 343 个位置。
                var base = new BlockPos(position.getBlockX(), position.getBlockY(), position.getBlockZ());
                if (preview && base.equals(searched)) return;
                searched = base;
                search: for (int z = -3; z <= 3; z++) for (int y = -3; y <= 3; y++) for (int x = -3; x <= 3; x++) {
                    var pos = new BlockPos(position.getBlockX() + x, position.getBlockY() + y, position.getBlockZ() + z);
                    if (attracts(storage, pos)) {
                        magnet = pos;
                        break search;
                    }
                }
            }
            if (magnet == null) return;
            var delta = new Vector(magnet.x() + .5, magnet.y() + .4, magnet.z() + .5).subtract(position.toVector());
            if (delta.lengthSquared() < 1e-12) return;
            double speed = velocity.length();
            velocity.multiply(.9).add(delta.normalize().multiply(speed * .1));
            if (!locked) velocity.multiply(.75);
        }

        // 拖尾只采样实际走过的线段，不能因棱镜加速或反射而穿墙。
        private void showWisp(Vector step) {
            var at = position.clone();
            double length = step.length();
            step.multiply(length > 1e-7 ? Math.min(.1 / length, .5) : 0);
            boolean recolor = spriteColor != properties.color;
            if (recolor) {
                spriteColor = properties.color;
                sprite = ManaSprite.glyph(ManaSprite.WISP, spriteColor);
            }
            for (int i = 0; i < wisps.length; i++) {
                var wisp = wisps[i];
                if (i > 0) at.subtract(step);
                if (wisp == null || !wisp.isValid()) {
                    wisps[i] = ManaSprite.spawn(at, sprite, OPACITY[i], diameter(i));
                } else {
                    if (recolor) wisp.text(sprite);
                    if (modified || mana != properties.startingMana) ManaSprite.resize(wisp, diameter(i), 0);
                    wisp.teleport(at);
                }
            }
        }

        private float diameter(int part) {
            return DIAMETERS[part] * Math.min(5, (float) mana / Math.max(1, properties.startingMana));
        }

        private void removeWisp() {
            for (var wisp : wisps) if (wisp != null) wisp.remove();
        }
    }
}
