package net.bailanya.cebotania.block;

import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.util.Vector;

/**
 * 魔力发射器：从附近的产魔花吸魔力，攒够就往朝向方向打。
 *
 * <p>行为对照上游：</p>
 * <ul>
 *   <li>有朝向（{@code facing} 属性，模型随之旋转）</li>
 *   <li>沿朝向直线探测，碰到能收魔力的方块就送（魔力池 / 符文祭坛 / 另一个发射器）</li>
 *   <li>探测距离 16 格，支持接力传输</li>
 *   <li>视觉上是"隔几秒飞过去一颗魔力球"，不是连续光束</li>
 * </ul>
 */
public final class SpreaderController extends ManaBlockController {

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

    /** 缓存上限 = 一发。 */
    public static final long CAPACITY = 1000L;
    /** 一次最多送出去多少。 */
    public static final long BURST = 200L;

    /** 这个发射器是哪种变体（按方块 ID 判断）。 */
    public Variant variant() {
        var entity = blockEntity();
        if (entity == null) {
            return Variant.MANA;
        }
        var state = entity.blockState();
        if (state == null) {
            return Variant.MANA;
        }
        String id = state.owner().value().id().value();
        if (id.contains("elven")) {
            return Variant.ELVEN;
        }
        if (id.contains("gaia")) {
            return Variant.GAIA;
        }
        if (id.contains("redstone")) {
            return Variant.REDSTONE;
        }
        return Variant.MANA;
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
    private String boundFlower;

    public SpreaderController(BlockEntity blockEntity) {
        super(blockEntity, CAPACITY);
    }

    /** 当前变体的容量。 */
    public long variantCapacity() {
        return variant().capacity;
    }

    @Override
    protected String rootKey() {
        return ROOT;
    }

    public int ticks() {
        return this.tickDebug;
    }

    public String boundFlower() {
        return this.boundFlower;
    }

    public void bindFlower(String position) {
        this.boundFlower = position;
        markChanged();
    }

    // —— 朝向（读写方块状态里的 facing）——

    public net.momirealms.craftengine.core.util.Direction facingDir() {
        BlockEntity entity = blockEntity();
        if (entity != null) {
            ImmutableBlockState state = entity.blockState();
            if (state != null) {
                var property = state.getProperty("facing");
                if (property != null) {
                    Object value = state.get(property);
                    if (value instanceof net.momirealms.craftengine.core.util.Direction dir) {
                        return dir;
                    }
                }
            }
        }
        return net.momirealms.craftengine.core.util.Direction.NORTH;
    }

    public String facingName() {
        return switch (facingDir()) {
            case EAST -> "东";
            case SOUTH -> "南";
            case WEST -> "西";
            case UP -> "上";
            case DOWN -> "下";
            default -> "北";
        };
    }

    /** 森林法杖右键：顺时针转 90°（方块状态和模型一起换）。 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public String rotate() {
        BlockEntity entity = blockEntity();
        if (entity == null || entity.world == null) {
            return facingName();
        }
        ImmutableBlockState state = entity.blockState();
        if (state == null) {
            return facingName();
        }
        var property = state.getProperty("facing");
        if (property == null) {
            return facingName();
        }
        ImmutableBlockState next = state.cycle(
                (net.momirealms.craftengine.core.block.property.Property) property);
        entity.world.setBlockStateAtIfLoaded(entity.pos, next);
        entity.setBlockState(next);
        markChanged();
        return facingName();
    }

    // —— 存档 ——

    @Override
    protected void saveExtra(CompoundTag tag) {
        tag.putBoolean("powered", lastPower);
        tag.putInt(COOLDOWN_KEY, this.cooldown);
        if (this.boundFlower != null) {
            tag.putString("bound", this.boundFlower);
        }
    }

    @Override
    protected void loadExtra(CompoundTag tag) {
        lastPower = tag.getBoolean("powered", true);
        this.cooldown = tag.getInt(COOLDOWN_KEY, 0);
        String bound = tag.getString("bound", "");
        this.boundFlower = bound.isEmpty() ? null : bound;
    }

    // —— 逐刻 ——

    @Override
    public void serverTick() {
        CEWorld world = world();
        BlockPos pos = position();
        if (world == null || pos == null) {
            return;
        }
        tick(world, pos);
    }

    public void tick(CEWorld ceWorld, BlockPos pos) {
        this.tickDebug++;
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
            var dir = facingDir();
            var direction = new Vector(dir.stepX(), dir.stepY(), dir.stepZ());
            var start = new Location(bukkit, pos.x() + 0.5, pos.y() + (0.5 - 1.0 / 1024), pos.z() + 0.5);
            var target = variant.needsRedstone ? null : targetAhead(ceWorld, pos, start, direction);
            if (variant.needsRedstone || target != null) {
                long sent = Math.min(this.mana, variant.burst);
                if (target != null) sent = Math.min(sent, target.room());
                if (sent > 0 && bus.bursts().launch(start, pos, direction, variant, sent)) {
                    extract(sent);
                    this.cooldown = BURST_INTERVAL;
                }
            }
        }
    }

    /** 沿朝向找第一个能收魔力的方块。 */
    private ManaBlockController targetAhead(CEWorld ceWorld, BlockPos pos, Location start, Vector direction) {
        World world = start.getWorld();
        for (int step = 1; step <= FIND_RADIUS; step++) {
            BlockPos probe = new BlockPos(
                    pos.x() + (int) direction.getX() * step,
                    pos.y() + (int) direction.getY() * step,
                    pos.z() + (int) direction.getZ() * step);
            if (probe.y() < world.getMinHeight() || probe.y() >= world.getMaxHeight()
                    || !world.isChunkLoaded(probe.x() >> 4, probe.z() >> 4)) return null;
            var entity = ceWorld.getBlockEntityAtIfLoaded(probe);
            if (ManaBursts.trigger(entity) != null) return null;
            var receiver = ManaBursts.receiver(entity);
            if (receiver != null) {
                if (receiver.room() <= 0) return null;
                if (receiver instanceof RunicAltarController altar && !altar.wantsMana()) return null;
                if (receiver instanceof SpreaderController next && !next.leadsToReceiver(0)) return null;
                return receiver;
            }
            if (ManaBursts.blocks(world.getBlockAt(probe.x(), probe.y(), probe.z()), start, direction, step + 1)) return null;
        }
        return null;
    }

    /**
     * 从**贴着**的魔力池直接抽魔力。
     *
     * <p>上游的发射器可以和池子贴在一起，直接把池子当自己的缓存用。
     * 这里照做：六面相邻的池子，按 tick 预算往里搬。</p>
     */
    private void pullFromAdjacentPools(CEWorld ceWorld, BlockPos pos) {
        long budget = Math.min(PULL_PER_TICK, room());
        if (budget <= 0) {
            return;
        }
        for (var dir : net.momirealms.craftengine.core.util.Direction.values()) {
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

    /**
     * 这条接力链最终能不能送到真正的接收方（魔力池 / 符文祭坛）。
     *
     * <p>下游全是发射器、末端什么也没接到的话，传过去就是白费魔力，
     * 所以这种链条既不传魔力、也不放粒子。</p>
     */
    private boolean leadsToReceiver(int depth) {
        if (depth > 8) {
            return false;   // 防环
        }
        CEWorld ceWorld = world();
        BlockPos pos = position();
        if (ceWorld == null || pos == null) {
            return false;
        }
        var dir = facingDir();
        for (int step = 1; step <= FIND_RADIUS; step++) {
            BlockPos probe = new BlockPos(
                    pos.x() + dir.stepX() * step,
                    pos.y() + dir.stepY() * step,
                    pos.z() + dir.stepZ() * step);
            BlockEntity entity = ceWorld.getBlockEntityAtIfLoaded(probe);
            if (entity == null) {
                continue;
            }
            if (entity.controller.get(ManaPoolController.class, 0) != null) {
                return true;
            }
            var avatar = entity.controller.get(AvatarController.class, 0);
            if (avatar != null) return avatar.room() > 0;
            if (ManaBursts.trigger(entity) != null) return false;
            var brewery = entity.controller.get(BreweryController.class, 0);
            if (brewery != null && brewery.room() > 0) return true;
            if (entity.controller.get(RunicAltarController.class, 0) != null) {
                return true;
            }
            SpreaderController next = entity.controller.get(SpreaderController.class, 0);
            if (next != null && next != this) {
                return next.leadsToReceiver(depth + 1);
            }
        }
        return false;
    }

    /** 扫描附近的花，按 tick 预算抽取。 */
    private void pullFromFlowers(CEWorld ceWorld, BlockPos pos) {
        long budget = Math.min(PULL_PER_TICK, room());
        if (budget <= 0) {
            return;
        }
        for (int dx = -PULL_RADIUS; dx <= PULL_RADIUS && budget > 0; dx++) {
            for (int dz = -PULL_RADIUS; dz <= PULL_RADIUS && budget > 0; dz++) {
                for (int dy = -3; dy <= 3 && budget > 0; dy++) {
                    BlockPos target = new BlockPos(pos.x() + dx, pos.y() + dy, pos.z() + dz);
                    BlockEntity entity = ceWorld.getBlockEntityAtIfLoaded(target);
                    if (entity == null) {
                        continue;
                    }
                    FlowerController flower = entity.controller.get(FlowerController.class, 0);
                    if (flower == null || flower.mana() <= 0) {
                        continue;
                    }
                    if (this.boundFlower != null) {
                        String key = target.x() + "," + target.y() + "," + target.z();
                        if (!this.boundFlower.equals(key)) {
                            continue;
                        }
                    }
                    long taken = flower.drain(Math.min(budget, flower.mana()));
                    if (taken > 0) {
                        insert(taken);
                        budget -= taken;
                    }
                }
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

    /** 容量按变体算（盖亚 6400，其他 1000）。 */
    @Override
    public long capacity() {
        return variant().capacity;
    }

    @Override
    public long room() {
        return Math.max(0, capacity() - this.mana);
    }
}
