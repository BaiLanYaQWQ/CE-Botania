package net.bailanya.cebotania.block;

import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.flower.FlowerLogic;
import net.bailanya.cebotania.flower.Entropinnyum;
import net.bailanya.cebotania.flower.Kekimurus;
import net.bailanya.cebotania.flower.SpectrolusCycle;
import net.bailanya.cebotania.flower.FlowerType;
import net.bailanya.cebotania.flower.MobFlowers;
import net.bailanya.cebotania.flower.FunctionalFlowers;
import net.bailanya.cebotania.flower.PastureSeeds;
import net.bailanya.cebotania.flower.SolegnoliaIndex;
import net.bailanya.cebotania.flower.EndoflameCycle;
import net.bailanya.cebotania.flower.FluidFlowerGenerator;
import net.bailanya.cebotania.flower.GourmaryllisCycle;
import net.bailanya.cebotania.flower.MunchdewCycle;
import net.bailanya.cebotania.flower.RafflowsiaHistory;
import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.World;
import org.bukkit.block.Block;

/**
 * 一朵花的方块实体。
 *
 * <p>两类花走不同的路：</p>
 * <ul>
 *   <li><b>产魔花</b>：自己往缓冲里灌魔力，等发射器来吸（{@link FlowerLogic}）</li>
 *   <li><b>功能花</b>：先做效果，做成了才从附近魔力池扣魔力（{@link FunctionalFlowers}）</li>
 * </ul>
 */
public final class FlowerController extends ManaBlockController {

    private static final String ROOT = "cebotania:flower";
    private static final String TICK_KEY = "tick";

    private final String flowerId;
    private final FlowerType type;
    private final int magnetSuppressionRange;
    private int tickCounter;
    private CellularLife garden;
    private final FlowerParticles particles;
    private final EndoflameCycle endoflame;
    private final FluidFlowerGenerator hydroangeas;
    private final FluidFlowerGenerator thermalily;
    private final GourmaryllisCycle gourmaryllis;
    private final MunchdewCycle munchdew;
    private final RafflowsiaHistory rafflowsia;
    private final SpectrolusCycle spectrolus;
    private static final int LINK_RANGE = 6;
    /** 产魔花绑定的收集器（魔力发射器）坐标；上游由花主动推向该收集器。 */
    private BlockPos collectorBinding;
    private boolean autoBinding = true;

    /** 方块被悄悄清掉（例如支撑没了）时，自己从调度里退出来。 */
    private int staleTicks;
    private long observedMana = -1;
    private int trend;

    public int manaTrend() { return trend; }

    public FlowerController(BlockEntity blockEntity, String flowerId) {
        super(blockEntity, FlowerType.byId(flowerId) == null
                ? 1000L : FlowerType.byId(flowerId).bufferCapacity);
        this.flowerId = flowerId;
        if (flowerId.equals("dandelifeon")) garden = new CellularLife(CellularLife.RANGE);
        endoflame = flowerId.equals("endoflame") ? new EndoflameCycle() : null;
        hydroangeas = flowerId.equals("hydroangeas")
                ? new FluidFlowerGenerator(FluidFlowerGenerator.Kind.WATER) : null;
        thermalily = flowerId.equals("thermalily")
                ? new FluidFlowerGenerator(FluidFlowerGenerator.Kind.LAVA) : null;
        gourmaryllis = flowerId.equals("gourmaryllis") ? new GourmaryllisCycle() : null;
        munchdew = flowerId.equals("munchdew") ? new MunchdewCycle() : null;
        rafflowsia = flowerId.equals("rafflowsia") ? new RafflowsiaHistory() : null;
        spectrolus = flowerId.equals("spectrolus") ? new SpectrolusCycle() : null;
        this.type = FlowerType.byId(flowerId);
        particles = type != null && type.kind == FlowerType.Kind.GENERATING ? new FlowerParticles(flowerId) : null;
        this.magnetSuppressionRange = switch (flowerId) {
            case "solegnolia", "floating_solegnolia" -> SolegnoliaIndex.RANGE;
            case "solegnolia_chibi", "floating_solegnolia_chibi" -> SolegnoliaIndex.CHIBI_RANGE;
            default -> 0;
        };
    }

    public void clearParticles() {
        if (particles != null) particles.clear();
    }

    public String flowerId() {
        return this.flowerId;
    }

    public FlowerType type() {
        return this.type;
    }

    public org.bukkit.DyeColor nextWool(World world) {
        return spectrolus == null ? null : spectrolus.color(world);
    }

    public SpectrolusCycle woolCycle() { return spectrolus; }

    public RafflowsiaHistory rafflowsiaHistory() { return rafflowsia; }

    public BlockPos boundCollector() { return collectorBinding; }

    private boolean isGeneratingFlower() {
        return type != null && type.kind == FlowerType.Kind.GENERATING;
    }

    /** 森林法杖完成绑定或测试调用：校验 6 格欧氏距离、目标为已加载的魔力发射器。 */
    public boolean bindCollector(BlockPos target) {
        if (!isGeneratingFlower() || target == null || !wouldBeValidBinding(target)) return false;
        setCollectorBinding(target);
        if (tickCounter > 0) emptyManaIntoCollector();
        return true;
    }

    private boolean wouldBeValidBinding(BlockPos target) {
        var w = world();
        var self = position();
        if (w == null || self == null || target == null) return false;
        long dx = target.x() - self.x(), dy = target.y() - self.y(), dz = target.z() - self.z();
        if (dx * dx + dy * dy + dz * dz > (long) LINK_RANGE * LINK_RANGE) return false;
        if (w.getChunkAtIfLoaded(target.x() >> 4, target.z() >> 4) == null) return false;
        var entity = w.getBlockEntityAtIfLoaded(target);
        return entity != null && entity.controller.get(SpreaderController.class, 0) != null;
    }

    private void setCollectorBinding(BlockPos target) {
        if (java.util.Objects.equals(collectorBinding, target)) return;
        collectorBinding = target;
        markChanged();
    }

    private void autoBindIfNeeded() {
        if (!autoBinding || !isGeneratingFlower()) return;
        autoBinding = false;
        if (!wouldBeValidBinding(collectorBinding)) setCollectorBinding(findClosestCollector());
        markChanged();
    }

    private BlockPos findClosestCollector() {
        var w = world();
        var self = position();
        if (w == null || self == null) return null;
        int minChunkX = (self.x() - LINK_RANGE) >> 4, maxChunkX = (self.x() + LINK_RANGE) >> 4;
        int minChunkZ = (self.z() - LINK_RANGE) >> 4, maxChunkZ = (self.z() + LINK_RANGE) >> 4;
        BlockPos closest = null;
        long best = Long.MAX_VALUE;
        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                var chunk = w.getChunkAtIfLoaded(cx, cz);
                if (chunk == null) continue;
                for (var entity : chunk.blockEntities()) {
                    if (entity.controller.get(SpreaderController.class, 0) == null) continue;
                    long dx = entity.pos.x() - self.x(), dy = entity.pos.y() - self.y(), dz = entity.pos.z() - self.z();
                    long distance = dx * dx + dy * dy + dz * dz;
                    if (distance <= (long) LINK_RANGE * LINK_RANGE && distance < best) {
                        best = distance;
                        closest = entity.pos;
                    }
                }
            }
        }
        return closest;
    }

    /** 上游 GeneratingFlowerBlockEntity.emptyManaIntoCollector：每刻把花内魔力推给绑定的发射器。 */
    private void emptyManaIntoCollector() {
        if (!isGeneratingFlower() || collectorBinding == null || mana() <= 0) return;
        var w = world();
        if (w == null) return;
        if (w.getChunkAtIfLoaded(collectorBinding.x() >> 4, collectorBinding.z() >> 4) == null) return;
        var entity = w.getBlockEntityAtIfLoaded(collectorBinding);
        if (entity == null) return;
        var spreader = entity.controller.get(SpreaderController.class, 0);
        if (spreader == null || spreader.room() <= 0) return;
        long moved = extract(Math.min(mana(), spreader.room()));
        if (moved > 0) spreader.insert(moved);
    }

    public int ticks() {
        return this.tickCounter;
    }

    @Override
    protected String rootKey() {
        return ROOT;
    }

    @Override
    protected void saveExtra(CompoundTag tag) {
        if (garden != null && garden.radius() != CellularLife.RANGE) tag.putInt("radius", garden.radius());
        if (endoflame != null) endoflame.save(tag);
        if (hydroangeas != null) hydroangeas.save(tag);
        if (thermalily != null) thermalily.save(tag);
        if (gourmaryllis != null) gourmaryllis.save(tag);
        if (munchdew != null) munchdew.save(tag);
        if (rafflowsia != null) rafflowsia.save(tag);
        if (spectrolus != null) spectrolus.save(tag);
        if (collectorBinding != null) {
            tag.putString("collector", collectorBinding.x() + "," + collectorBinding.y() + "," + collectorBinding.z());
        }
        tag.putBoolean("autoBinding", autoBinding);
        tag.putInt(TICK_KEY, this.tickCounter);
    }

    @Override
    protected void loadExtra(CompoundTag tag) {
        if (garden != null) {
            int radius = tag.getInt("radius", CellularLife.RANGE);
            if (radius < 0) radius = CellularLife.RANGE;
            if (radius != garden.radius()) garden = new CellularLife(radius);
        }
        if (endoflame != null) endoflame.load(tag);
        if (hydroangeas != null) hydroangeas.load(tag);
        if (thermalily != null) thermalily.load(tag);
        if (gourmaryllis != null) gourmaryllis.load(tag);
        if (munchdew != null) munchdew.load(tag);
        if (rafflowsia != null) rafflowsia.load(tag);
        if (spectrolus != null) spectrolus.load(tag);
        collectorBinding = parseCollector(tag.getString("collector", ""));
        autoBinding = tag.getBoolean("autoBinding", true);
        this.tickCounter = tag.getInt(TICK_KEY, 0);
    }

    private static BlockPos parseCollector(String value) {
        if (value == null || value.isBlank()) return null;
        String[] parts = value.split(",");
        if (parts.length != 3) return null;
        try {
            return new BlockPos(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim()));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    @Override
    public void serverTick() {
        CEWorld world = world();
        BlockPos pos = position();
        if (world == null || pos == null) {
            return;
        }
        tick(world, pos);
    }

    /** 由逐刻调度调用。 */
    public void tick(CEWorld ceWorld, BlockPos pos) {
        if (this.type == null && this.magnetSuppressionRange == 0) {
            return;
        }
        World world = Platform.bukkit(ceWorld);
        if (world == null) {
            return;
        }
        Block block = world.getBlockAt(pos.x(), pos.y(), pos.z());
        var state = block.isEmpty() ? null : CraftEngineBlocks.getCustomBlockState(block);
        boolean missing = state == null || state.isEmpty() || !state.owner().value().id().value().equals(this.flowerId);
        if ("bergamute".equals(this.flowerId)) BotaniaRuntime.tickBus().bergamute(this, missing ? null : block);
        if (this.magnetSuppressionRange > 0) {
            var bus = BotaniaRuntime.tickBus();
            if (bus != null) {
                int range = missing || block.getBlockPower() > 0 ? 0 : this.magnetSuppressionRange;
                bus.updateSolegnolia(this, block, range);
            }
        }
        // 方块已经不在了：连续几次就注销，避免在调度池里空转
        if (missing) {
            clearParticles();
            if (++this.staleTicks > 20) {
                onRemove();
            }
            return;
        }
        this.staleTicks = 0;
        if (this.magnetSuppressionRange > 0) {
            this.tickCounter++;
            return;
        }
        if (isGeneratingFlower()) {
            autoBindIfNeeded();
            emptyManaIntoCollector();
        }

        if (flowerId.equals("manastar")) {
            monitorPools(ceWorld, block, pos);
            return;
        }
        long before = mana();
        if (garden != null) {
            tickCounter++;
            insert(garden.tick(block, ceWorld, pos, world.getGameTime(), type.intervalTicks) * type.manaPerAction);
        } else if (flowerId.equals("narslimmus")) {
            tickCounter++;
            if ((world.getGameTime() + positionSeed(pos)) % type.intervalTicks == 0) {
                insert(MobFlowers.eatSlime(block, type.manaPerAction));
            }
        } else if (flowerId.equals("shulk_me_not")) {
            tickCounter++;
            if (room() >= type.manaPerAction && MobFlowers.eatShulker(block)) insert(type.manaPerAction);
        } else {
            if (!flowerId.equals("hydroangeas") && !flowerId.startsWith("floating_")
                    && PastureSeeds.isAboveEnchantedSoil(block)) {
                tickFlower(world, block, pos, state);
            }
            tickFlower(world, block, pos, state);
        }
        if (particles != null) particles.tick(block, flowerId, mana() > before, mana(), capacity());
    }

    // Same 48-bit position phase as SpecialFlowerBlockEntity. Do not synchronize all slime scans.
    private static long positionSeed(BlockPos pos) {
        long n = (long) (pos.x() * 3129871) ^ pos.z() * 116129781L ^ pos.y();
        return (n * n * 42317861L + n * 11L) >>> 16;
    }

    // Compare the sum, so transfers between two adjacent pools do not create a false signal.
    private void monitorPools(CEWorld storage, Block block, BlockPos pos) {
        long tick = block.getWorld().getGameTime();
        tickCounter++;
        if (observedMana < 0 || tick % type.intervalTicks == 0) {
            long total = 0;
            for (var side : ManaPoolModifiers.HORIZONTAL) {
                var pool = ManaRouterController.poolAt(storage, pos, side);
                if (pool != null) total += pool.mana();
            }
            trend = observedMana < 0 ? 0 : Long.compare(total, observedMana);
            if (observedMana < 0 || tick % 60 == 0) observedMana = total;
        }
        if (trend != 0 && java.util.concurrent.ThreadLocalRandom.current().nextDouble() < .4) {
            var color = trend > 0 ? org.bukkit.Color.fromRGB(13, 13, 255) : org.bukkit.Color.fromRGB(255, 13, 13);
            block.getWorld().spawnParticle(org.bukkit.Particle.DUST, block.getLocation().add(.5, .75, .5),
                    1, .14, .09, .14, 0, new org.bukkit.Particle.DustOptions(color, .8f));
        }
    }

    private void tickFlower(World world, Block block, BlockPos pos, ImmutableBlockState state) {
        this.tickCounter++;
        if (endoflame != null) {
            insert(endoflame.tick(block, world.getGameTime(), mana(), capacity()));
            if (endoflame.dirty()) markChanged();
            return;
        }
        if (hydroangeas != null) {
            insert(hydroangeas.tick(block, world.getGameTime(), mana(), capacity()));
            if (hydroangeas.dirty()) markChanged();
            return;
        }
        if (thermalily != null) {
            insert(thermalily.tick(block, world.getGameTime(), mana(), capacity()));
            if (thermalily.dirty()) markChanged();
            return;
        }
        if (gourmaryllis != null) {
            insert(gourmaryllis.tick(block, world.getGameTime(), mana(), capacity()));
            if (gourmaryllis.dirty()) markChanged();
            return;
        }
        if (munchdew != null) {
            insert(munchdew.tick(block, world.getGameTime(), mana(), capacity()));
            if (munchdew.dirty()) markChanged();
            return;
        }

        if (spectrolus != null) {
            long produced = spectrolus.tick(block);
            if (produced > 0 && insert(produced) == 0) markChanged();
            particles.nextWool(spectrolus.color(world));
            return;
        }
        if (flowerId.equals("entropinnyum")) {
            if (mana() == 0) insert(Entropinnyum.tick(block));
            return;
        }
        if (flowerId.equals("kekimurus")) {
            // 用世界时间错峰，卸载区块再回来也不重置 80 刻周期。
            if ((world.getGameTime() + positionSeed(pos)) % type.intervalTicks == 0
                    && room() >= type.manaPerAction && Kekimurus.eatSlice(block)) insert(type.manaPerAction);
            return;
        }
        if (this.tickCounter % Math.max(1, this.type.intervalTicks) != 0) {
            return;
        }

        // —— 功能花：没有魔力池就完全不动，有才做事 ——
        if (this.type.kind == FlowerType.Kind.FUNCTIONAL) {
            FunctionalFlowers.pulse(block, this.type);
            return;
        }

        // —— 产魔花：判定环境，往缓冲里灌 ——
        if (room() <= 0) {
            return;
        }
        if (rafflowsia != null) {
            if (room() >= 2100) {
                int generated = rafflowsia.consume(block, BotaniaRuntime.recipes().tags());
                if (generated == 0) markChanged(); // Repeating one flower can reduce the reward to zero.
                else if (generated > 0) insert(generated);
            }
            return;
        }
        FlowerLogic.Consumed consumed = new FlowerLogic.Consumed();
        long generated = FlowerLogic.generate(world, block, this.type.logic, this.type, consumed);
        if (generated <= 0) {
            return;
        }
        if (consumed.any()) {
            particles.consumed(block, consumed);
            consumed.clear();
        }
        insert(generated);
    }

    /** 发射器来吸：最多拿走缓冲里现成的量。 */
    public long drain(long amount) {
        return extract(amount);
    }
}
