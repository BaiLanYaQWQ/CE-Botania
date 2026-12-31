package net.bailanya.cebotania.block;

import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.core.util.Direction;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;

/** A native CE furniture controller. Its metadata entity owns the save data and the hitbox. */
public final class SpreaderController extends FurnitureController implements ManaReceiver {
    // Leave room to click the floor in front of the player without accidentally aiming straight up.
    private static final float VERTICAL_PLACEMENT_PITCH = 75;
    private final BukkitFurniture instance;
    private final Variant variant;
    private BlockPos pos;
    private CEWorld storage;
    private long mana;
    private Direction facing = Direction.NORTH;
    private double yaw = Double.NaN;
    private double pitch;
    private int offset;
    private double renderedYaw = Double.NaN;
    private double renderedPitch;
    private ItemDisplay model;

    private static final String ROOT = "cebotania:spreader";
    private static final String COOLDOWN_KEY = "cooldown";

    /** 发射器变体（对应上游 ManaSpreaderBlock.Variant）。 */
    public enum Variant {
        MANA(1000L, 160L, 1.0f, 60, 4, false),
        REDSTONE(1000L, 160L, 1.0f, 60, 4, true),
        ELVEN(1000L, 240L, 1.25f, 80, 4, false),
        GAIA(6400L, 640L, 2.0f, 120, 20, false);

        public final long capacity;
        public final long burst;
        public final float speed;
        final int preLossTicks;
        final int lossPerTick;
        public final boolean needsRedstone;

        Variant(long capacity, long burst, float speed, int preLossTicks, int lossPerTick, boolean needsRedstone) {
            this.capacity = capacity;
            this.burst = burst;
            this.speed = speed;
            this.preLossTicks = preLossTicks;
            this.lossPerTick = lossPerTick;
            this.needsRedstone = needsRedstone;
        }
    }

    public Variant variant() { return variant; }

    public static boolean isSpreader(Key key) {
        return key.namespace().equals("botania") && switch (key.value()) {
            case "mana_spreader", "elven_spreader", "redstone_spreader", "gaia_spreader" -> true;
            default -> false;
        };
    }

    /** 吸花的半径。 */
    private static final int PULL_RADIUS = 6;
    /** 沿朝向探测的距离。 */
    private static final int FIND_RADIUS = 16;
    /** 每 tick 最多从花吸多少。 */
    private static final long PULL_PER_TICK = 200L;
    /** 两次发射之间的刻数。 */
    private static final int BURST_INTERVAL = 10;
    private boolean lastPower = true;
    private int cooldown;
    private int tickDebug;

    /** 被森林法杖绑定过来的花（坐标）；null = 吸附近所有花。 */
    private BlockPos boundFlower;
    private static final Comparator<BlockEntity> SOURCE_ORDER = Comparator
            .comparingInt((BlockEntity entity) -> entity.pos.x())
            .thenComparingInt(entity -> entity.pos.z()).thenComparingInt(entity -> entity.pos.y());

    SpreaderController(Furniture furniture) {
        super(furniture);
        instance = (BukkitFurniture) furniture;
        variant = switch (instance.id().value()) {
            case "elven_spreader" -> Variant.ELVEN;
            case "gaia_spreader" -> Variant.GAIA;
            case "redstone_spreader" -> Variant.REDSTONE;
            default -> Variant.MANA;
        };
    }

    public static SpreaderController at(CEWorld world, BlockPos pos) {
        var bus = BotaniaRuntime.tickBus();
        return bus == null || world == null ? null : bus.spreader(world, pos);
    }

    /** Programmatic placement for save migration, the demo line and isolated tests. */
    public static SpreaderController place(Location location, Key id, Direction direction) {
        var block = location.getBlock();
        var storage = BukkitAdaptor.adapt(block.getWorld()).storageWorld();
        var at = new BlockPos(block.getX(), block.getY(), block.getZ());
        if (!isSpreader(id) || storage == null || at(storage, at) != null) return null;
        var placed = CraftEngineFurniture.place(block.getLocation().add(.5, 0, .5), id, "ground", false);
        if (placed == null) return null;
        var spreader = placed.controller.get(SpreaderController.class, 0);
        if (spreader == null) {
            CraftEngineFurniture.remove(placed, false, false);
            return null;
        }
        spreader.facing = direction;
        spreader.yaw = Double.NaN;
        spreader.markChanged();
        spreader.updateModel();
        return spreader;
    }

    public CEWorld storage() { return storage; }
    public BlockPos position() { return pos; }
    org.bukkit.block.Block block() { return Platform.blockAt(storage, pos); }

    @Override public void onLoad() {
        var location = instance.location();
        storage = BukkitAdaptor.adapt(location.getWorld()).storageWorld();
        // The entity is anchored to the clicked face. The actual cube can lie in another cell.
        var bounds = instance.hitboxes().getFirst().part(0).aabb();
        pos = new BlockPos((int) Math.floor((bounds.minX + bounds.maxX) / 2),
                (int) Math.floor((bounds.minY + bounds.maxY) / 2),
                (int) Math.floor((bounds.minZ + bounds.maxZ) / 2));
        var bus = BotaniaRuntime.tickBus();
        if (storage != null && bus != null) bus.register(this);
    }

    @Override public void onPlace(Player player) {
        if (player != null && player.platformPlayer() instanceof org.bukkit.entity.Player bukkit) {
            var look = bukkit.getLocation();
            if (bukkit.isSneaking()) {
                setAngles(look.getYaw() + 180, -look.getPitch());
                return;
            }
            double tilt = Math.abs(look.getPitch()) >= VERTICAL_PLACEMENT_PITCH
                    ? Math.copySign(90.0, -look.getPitch()) : 0;
            setAngles(Math.round(look.getYaw() / 45.0) * 45 + 180, tilt);
        }
    }

    public void clearModel() {
        if (model != null) model.remove();
        model = null;
    }

    @Override public void onUnload() {
        var bus = BotaniaRuntime.tickBus();
        if (bus != null && storage != null) bus.unregister(this);
        clearModel();
    }

    @Override public void postRemove(Player player) { onUnload(); }

    private void markChanged() { instance.setUnsaved(); }
    public long mana() { return mana; }
    public long capacity() { return variant.capacity; }
    @Override public long room() { return Math.max(0, capacity() - mana); }

    @Override public long insert(long amount) {
        long accepted = Math.clamp(amount, 0L, room());
        if (accepted > 0) { mana += accepted; markChanged(); }
        return accepted;
    }

    public long extract(long amount) {
        long taken = Math.clamp(amount, 0L, mana);
        if (taken > 0) { mana -= taken; markChanged(); }
        return taken;
    }

    public int ticks() {
        return this.tickDebug;
    }

    public String boundFlower() {
        return boundFlower == null ? null : boundFlower.x() + "," + boundFlower.y() + "," + boundFlower.z();
    }

    public void bindFlower(String position) {
        boundFlower = parsePosition(position);
        markChanged();
    }

    private static BlockPos parsePosition(String value) {
        if (value == null || value.isEmpty()) return null;
        String[] parts = value.split(",");
        if (parts.length != 3) return null;
        try {
            return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public String rotate() {
        setAngles(yaw() + 90, pitch());
        return facingName();
    }

    public int rotationOffset() { return offset; }

    void turn(int degrees) {
        offset = Math.floorMod(offset + degrees, 360);
        markChanged();
        updateModel();
    }

    // Minecraft angles: yaw 0 faces south, positive pitch points down.
    private double yaw() {
        if (Double.isFinite(yaw)) return yaw + offset;
        return offset + switch (facing) {
            case NORTH -> 180;
            case EAST -> -90;
            case WEST -> 90;
            default -> 0;
        };
    }

    private double pitch() {
        return Double.isFinite(yaw) ? pitch : -90 * facing.stepY();
    }

    public Vector aim() {
        double y = Math.toRadians(yaw()), p = Math.toRadians(pitch());
        var aim = new Vector(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p));
        // Keep axis-aligned shots on their intended grid line even at chunk boundaries.
        if (Math.abs(aim.getX()) < 1e-10) aim.setX(0);
        if (Math.abs(aim.getY()) < 1e-10) aim.setY(0);
        if (Math.abs(aim.getZ()) < 1e-10) aim.setZ(0);
        return aim;
    }

    void aimAt(org.bukkit.block.Block target) {
        var box = target.getBoundingBox();
        var center = box.getVolume() == 0 ? target.getLocation().toCenterLocation().toVector() : box.getCenter();
        var delta = center.subtract(block().getLocation().toCenterLocation().toVector());
        double horizontal = Math.hypot(delta.getX(), delta.getZ());
        setAngles(horizontal == 0 ? yaw() : Math.toDegrees(Math.atan2(-delta.getX(), delta.getZ())),
                -Math.toDegrees(Math.atan2(delta.getY(), horizontal)));
    }

    void aimByHand(Vector hit, boolean verticalFace) {
        double x = hit.getX() - .5, z = hit.getZ() - .5;
        double heading = verticalFace || x == 0 && z == 0 ? yaw() : Math.toDegrees(Math.atan2(-z, x));
        setAngles(heading, (.5 - hit.getY()) * 180);
    }

    private void setAngles(double heading, double tilt) {
        if (!Double.isFinite(heading) || !Double.isFinite(tilt)) return;
        yaw = heading % 360;
        pitch = Math.clamp(tilt, -90.0, 90.0);
        offset = 0;
        updateModel();
        markChanged();
    }

    private void updateModel() {
        double heading = yaw(), tilt = pitch();
        if (model != null && model.isValid() && renderedYaw == heading && renderedPitch == tilt) return;
        if (storage == null || pos == null) return;
        var block = block();
        if (block == null) return;
        var part = model != null && model.isValid() ? model
                : DeviceController.createDisplay(block, "botania:render/" + instance.id().value(), false);
        var rotation = new Quaternionf().rotateY((float) Math.toRadians(-heading))
                .rotateX((float) Math.toRadians(tilt));
        DeviceController.pose(part, new Vector3f(), rotation, new Vector3f(1), part == model ? 1 : 0);
        model = part;
        renderedYaw = heading;
        renderedPitch = tilt;
    }

    public String facingName() {
        if (pitch() == -90) return "上";
        if (pitch() == 90) return "下";
        if (Double.isFinite(yaw) || offset != 0 && facing.stepY() == 0) {
            return Math.floorMod(Math.round(yaw() + 180), 360) + "°（北为 0°）  仰角 " + Math.round(-pitch()) + "°";
        }
        return switch (facing) {
            case EAST -> "东";
            case SOUTH -> "南";
            case WEST -> "西";
            case UP -> "上";
            case DOWN -> "下";
            default -> "北";
        };
    }

    // —— 存档 ——

    @Override
    public void saveCustomData(CompoundTag root) {
        var tag = new CompoundTag();
        root.put(ROOT, tag);
        tag.putLong("mana", mana);
        tag.putString("facing", facing.name());
        if (Double.isFinite(yaw)) {
            tag.putDouble("yaw", yaw);
            tag.putDouble("pitch", pitch);
        }
        tag.putInt("offset", offset);
        tag.putBoolean("powered", lastPower);
        tag.putInt(COOLDOWN_KEY, this.cooldown);
        if (this.boundFlower != null) {
            tag.putString("bound", boundFlower());
        }
    }

    @Override
    public void loadCustomData(CompoundTag root) {
        var tag = root.getCompound(ROOT);
        if (tag == null) return;
        mana = Math.clamp(tag.getLong("mana", 0), 0L, capacity());
        for (var dir : Direction.values()) {
            if (dir.name().equals(tag.getString("facing", ""))) facing = dir;
        }
        yaw = tag.getDouble("yaw", Double.NaN);
        pitch = tag.getDouble("pitch", 0);
        if (!Double.isFinite(pitch) || Math.abs(pitch) > 90) yaw = Double.NaN;
        offset = Math.floorMod(tag.getInt("offset", 0), 360);
        lastPower = tag.getBoolean("powered", true);
        this.cooldown = variant.needsRedstone ? 0 : tag.getInt(COOLDOWN_KEY, 0);
        boundFlower = parsePosition(tag.getString("bound", ""));
    }

    // —— 逐刻 ——

    public void serverTick() {
        if (!instance.isValid()) {
            onUnload();
            return;
        }
        if (storage == null || pos == null) return;
        if (storage.getChunkAtIfLoaded(pos.x() >> 4, pos.z() >> 4) == null) {
            clearModel();
            return;
        }
        tick(storage, pos);
    }

    public void tick(CEWorld ceWorld, BlockPos pos) {
        this.tickDebug++;
        updateModel();
        if (this.cooldown > 0) {
            this.cooldown--;
        }
        // 1) 缓存没满：先看有没有贴着的魔力池（上游可以贴着池子直接抽）
        if (room() > 0) {
            pullFromAdjacentPools(ceWorld, pos);
        }
        // 2) 还不够就从附近的花吸
        if (room() > 0) {
            pullFromFlowers(ceWorld, pos);
        }
        // A pulse spreader can fire into open space, including at hourglasses and torches.
        Variant variant = variant();
        boolean powered = hasRedstoneSignal(ceWorld, pos);
        boolean enabled = variant.needsRedstone ? powered && !lastPower : !powered;
        if (variant.needsRedstone && powered != lastPower) {
            lastPower = powered;
            markChanged();
        }
        if (enabled && this.mana >= (variant.needsRedstone ? variant.burst : 1) && this.cooldown <= 0) {
            var bus = BotaniaRuntime.tickBus();
            var bukkit = Platform.bukkit(ceWorld);
            if (bus == null || bukkit == null || bus.bursts().inFlight(bukkit, pos)) return;
            var direction = aim();
            var start = new Location(bukkit, pos.x() + 0.5, pos.y() + (0.5 - 1.0 / 1024), pos.z() + 0.5);
            var target = variant.needsRedstone ? null : targetAhead(ceWorld, pos, start, direction, 0);
            if (variant.needsRedstone || target != null) {
                long sent = Math.min(this.mana, variant.burst);
                if (target != null) sent = Math.min(sent, target.room());
                if (sent > 0 && bus.bursts().launch(start, pos, direction, variant, sent)) {
                    extract(sent);
                    // A pulse spreader is ready for the next rising edge as soon as this burst dies.
                    this.cooldown = variant.needsRedstone ? 0 : BURST_INTERVAL;
                }
            }
        }
    }

    /** 沿朝向找第一个能收魔力的方块。 */
    private ManaReceiver targetAhead(CEWorld ceWorld, BlockPos pos, Location start, Vector direction, int depth) {
        var receiver = ManaBursts.probe(ceWorld, pos, start, direction, FIND_RADIUS);
        if (receiver == null || receiver.room() <= 0) return null;
        if (receiver instanceof RunicAltarController altar && !altar.wantsMana()) return null;
        if (receiver instanceof SpreaderController next) {
            if (next == this || depth >= 8) return null;
            var at = next.position();
            var from = new Location(start.getWorld(), at.x() + .5, at.y() + (.5 - 1.0 / 1024), at.z() + .5);
            if (next.targetAhead(ceWorld, at, from, next.aim(), depth + 1) == null) return null;
        }
        return receiver;
    }

    private void pullFromAdjacentPools(CEWorld ceWorld, BlockPos pos) {
        long budget = Math.min(PULL_PER_TICK, room());
        if (budget <= 0) {
            return;
        }
        for (var dir : Direction.values()) {
            BlockPos probe = new BlockPos(
                    pos.x() + dir.stepX(), pos.y() + dir.stepY(), pos.z() + dir.stepZ());
            BlockEntity entity = ceWorld.getBlockEntityAtIfLoaded(probe);
            if (entity == null) {
                continue;
            }
            ManaPoolController pool = entity.controller.get(ManaPoolController.class, 0);
            if (pool == null || pool.mana() <= 0) {
                continue;
            }
            long taken = pool.extract(Math.min(budget, pool.mana()));
            if (taken > 0) {
                insert(taken);
                budget -= taken;
            }
            if (budget <= 0) {
                break;
            }
        }
    }

    /** A binding needs a single lookup. Otherwise the 13×7×13 range touches at most four chunks. */
    private void pullFromFlowers(CEWorld world, BlockPos origin) {
        long budget = Math.min(PULL_PER_TICK, room());
        if (boundFlower != null) {
            if (inFlowerRange(origin, boundFlower)) {
                var entity = world.getBlockEntityAtIfLoaded(boundFlower);
                if (entity != null) pullFrom(entity, budget);
            }
            return;
        }

        ArrayList<BlockEntity> sources = null;
        for (int x = (origin.x() - PULL_RADIUS) >> 4; x <= (origin.x() + PULL_RADIUS) >> 4; x++) {
            for (int z = (origin.z() - PULL_RADIUS) >> 4; z <= (origin.z() + PULL_RADIUS) >> 4; z++) {
                var chunk = world.getChunkAtIfLoaded(x, z);
                if (chunk == null) continue;
                for (var entity : chunk.blockEntities()) {
                    if (!inFlowerRange(origin, entity.pos)) continue;
                    var flower = entity.controller.get(FlowerController.class, 0);
                    if (flower == null || flower.mana() <= 0) continue;
                    if (sources == null) sources = new ArrayList<>();
                    sources.add(entity);
                }
            }
        }
        if (sources == null) return;
        // Preserve the former x, z, y order when multiple flowers compete for the last few points.
        sources.sort(SOURCE_ORDER);
        for (var entity : sources) {
            budget -= pullFrom(entity, budget);
            if (budget <= 0) break;
        }
    }

    private boolean inFlowerRange(BlockPos from, BlockPos to) {
        return Math.abs(from.x() - to.x()) <= PULL_RADIUS && Math.abs(from.z() - to.z()) <= PULL_RADIUS
                && Math.abs(from.y() - to.y()) <= 3;
    }

    private long pullFrom(BlockEntity entity, long amount) {
        var flower = entity.controller.get(FlowerController.class, 0);
        return flower == null ? 0 : insert(flower.drain(amount));
    }

    /** 检查方块周围有没有红石信号（红石发射器用）。 */
    private boolean hasRedstoneSignal(CEWorld ceWorld, BlockPos pos) {
        var bukkit = net.bailanya.cebotania.platform.Platform.bukkit(ceWorld);
        if (bukkit == null) {
            return false;
        }
        try {
            var block = bukkit.getBlockAt(pos.x(), pos.y(), pos.z());
            return block.getBlockPower() > 0 || block.isBlockPowered();
        } catch (Throwable ignored) {
            return false;
        }
    }
}
