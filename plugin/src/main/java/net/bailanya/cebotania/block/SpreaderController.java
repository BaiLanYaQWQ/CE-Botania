package net.bailanya.cebotania.block;

import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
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


/** 真实方块保存朝向和魔力，临时展示实体只负责自由旋转。 */
public final class SpreaderController extends ManaBlockController {
    // Leave room to click the floor in front of the player without accidentally aiming straight up.
    private static final float VERTICAL_PLACEMENT_PITCH = 75;
    private final Variant variant;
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

    /** 沿朝向探测的距离。 */
    private static final int FIND_RADIUS = 16;
    /** 两次发射之间的刻数。 */
    private static final int BURST_INTERVAL = 10;
    private boolean lastPower = true;
    private int cooldown;
    private int tickDebug;

    SpreaderController(BlockEntity entity) {
        this(entity, variantOf(entity));
    }

    private SpreaderController(BlockEntity entity, Variant variant) {
        super(entity, variant.capacity);
        this.variant = variant;
        var state = entity.blockState();
        facing = state.get(state.<Direction>getProperty("facing"));
    }

    private static Variant variantOf(BlockEntity entity) {
        return switch (entity.blockState().owner().value().id().value()) {
            case "elven_spreader" -> Variant.ELVEN;
            case "gaia_spreader" -> Variant.GAIA;
            case "redstone_spreader" -> Variant.REDSTONE;
            default -> Variant.MANA;
        };
    }

    public static SpreaderController at(CEWorld world, BlockPos pos) {
        var entity = world == null ? null : world.getBlockEntityAtIfLoaded(pos, false);
        return entity == null ? null : entity.controller.get(SpreaderController.class, 0);
    }

    public static SpreaderController place(Location location, Key id, Direction direction) {
        var block = location.getBlock();
        var storage = BukkitAdaptor.adapt(block.getWorld()).storageWorld();
        var at = new BlockPos(block.getX(), block.getY(), block.getZ());
        if (!isSpreader(id) || storage == null || !block.isEmpty() || !CraftEngineBlocks.place(location, id, false)) return null;
        var spreader = at(storage, at);
        if (spreader == null) {
            CraftEngineBlocks.remove(block, false);
            return null;
        }
        spreader.facing = direction;
        spreader.markChanged();
        spreader.updateModel();
        return spreader;
    }

    org.bukkit.block.Block block() { return Platform.blockAt(world(), position()); }

    public void onPlace(org.bukkit.entity.Player bukkit) {
        var look = bukkit.getLocation();
        if (bukkit.isSneaking()) {
            setAngles(look.getYaw() + 180, -look.getPitch());
            return;
        }
        double tilt = Math.abs(look.getPitch()) >= VERTICAL_PLACEMENT_PITCH
                ? Math.copySign(90.0, -look.getPitch()) : 0;
        setAngles(Math.round(look.getYaw() / 45.0) * 45 + 180, tilt);
    }

    public void clearModel() {
        if (model != null) model.remove();
        model = null;
    }

    @Override protected String rootKey() { return ROOT; }

    public int ticks() {
        return this.tickDebug;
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
        if (at(world(), position()) != this) return;
        var block = block();
        if (block == null) return;
        var part = model != null && model.isValid() ? model
                : DeviceController.createDisplay(block, "botania:render/" + blockEntity().blockState().owner().value().id().value(), false);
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
    protected void saveExtra(CompoundTag tag) {
        tag.putString("facing", facing.name());
        if (Double.isFinite(yaw)) {
            tag.putDouble("yaw", yaw);
            tag.putDouble("pitch", pitch);
        }
        tag.putInt("offset", offset);
        tag.putBoolean("powered", lastPower);
        tag.putInt(COOLDOWN_KEY, this.cooldown);
    }

    @Override
    protected void loadExtra(CompoundTag tag) {
        for (var dir : Direction.values()) {
            if (dir.name().equals(tag.getString("facing", ""))) facing = dir;
        }
        yaw = tag.getDouble("yaw", Double.NaN);
        pitch = tag.getDouble("pitch", 0);
        if (!Double.isFinite(pitch) || Math.abs(pitch) > 90) yaw = Double.NaN;
        offset = Math.floorMod(tag.getInt("offset", 0), 360);
        lastPower = tag.getBoolean("powered", true);
        this.cooldown = variant.needsRedstone ? 0 : tag.getInt(COOLDOWN_KEY, 0);
    }

    // —— 逐刻 ——

    @Override public void serverTick() {
        if (at(world(), position()) != this) {
            clearModel();
            return;
        }
        tick(world(), position());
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
        // 产魔花现在自己把魔力推给绑定的发射器（上游 GeneratingFlowerBlockEntity 模型）。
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
        for (var dir : Direction.values()) {
            if (room() <= 0) break;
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
            long taken = pool.extract(Math.min(room(), pool.mana()));
            if (taken > 0) {
                insert(taken);
            }
        }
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
