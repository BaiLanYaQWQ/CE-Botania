package net.bailanya.cebotania.block;

import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.flower.FlowerLogic;
import net.bailanya.cebotania.flower.FlowerType;
import net.bailanya.cebotania.flower.MobFlowers;
import net.bailanya.cebotania.flower.FunctionalFlowers;
import net.bailanya.cebotania.flower.PastureSeeds;
import net.bailanya.cebotania.flower.SolegnoliaIndex;
import net.bailanya.cebotania.flower.ThermalilyCycle;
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
    private final ThermalilyCycle thermalily;
    private final RafflowsiaHistory rafflowsia;

    /** 萤火之焰：当前这份燃料还能烧多少刻（0 = 没在烧）。 */
    private int burnTicks;
    /** 上一个吃掉的燃料是什么（给玩家看）。 */
    private String burningFuel;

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
        thermalily = flowerId.equals("thermalily") ? new ThermalilyCycle() : null;
        rafflowsia = flowerId.equals("rafflowsia") ? new RafflowsiaHistory() : null;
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

    public int comparatorSignal() { return thermalily == null ? 0 : thermalily.signal(); }

    public int ticks() {
        return this.tickCounter;
    }

    @Override
    protected String rootKey() {
        return ROOT;
    }

    @Override
    protected void saveExtra(CompoundTag tag) {
        if (garden != null) tag.putInt("radius", garden.radius());
        if (thermalily != null) thermalily.save(tag);
        if (rafflowsia != null) rafflowsia.save(tag);
        tag.putInt(TICK_KEY, this.tickCounter);
        tag.putInt("burn", this.burnTicks);
        if (this.burningFuel != null) {
            tag.putString("fuel", this.burningFuel);
        }
    }

    @Override
    protected void loadExtra(CompoundTag tag) {
        if (garden != null) {
            int radius = Math.clamp(tag.getInt("radius", CellularLife.RANGE), 1, CellularLife.RANGE);
            if (radius != garden.radius()) garden = new CellularLife(radius);
        }
        if (thermalily != null) thermalily.load(tag);
        if (rafflowsia != null) rafflowsia.load(tag);
        this.tickCounter = tag.getInt(TICK_KEY, 0);
        this.burnTicks = tag.getInt("burn", 0);
        String fuel = tag.getString("fuel", "");
        this.burningFuel = fuel.isEmpty() ? null : fuel;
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
        // —— 萤火之焰：一份燃料持续烧，1 mana/tick，烧完才吃下一份 ——
        if ("fuel".equals(this.type.logic)) {
            tickEndoflame(world, block);
            return;
        }

        this.tickCounter++;
        if (thermalily != null) {
            int before = thermalily.signal();
            boolean active = thermalily.active();
            insert(thermalily.tick(block, room() > 0));
            if (before != thermalily.signal()) {
                var level = net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy.INSTANCE.getWorld(world);
                var nativeState = state.customBlockState().minecraftState();
                net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy.INSTANCE.updateNeighbourForOutputSignal(level,
                        net.momirealms.craftengine.bukkit.util.LocationUtils.toBlockPos(pos),
                        net.momirealms.craftengine.bukkit.util.BlockStateUtils.getBlockOwner(nativeState));
            }
            if (active || thermalily.active()) markChanged();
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

    /**
     * 萤火之焰的燃烧循环。
     *
     * <p>上游口径：吃一份可燃物 → 燃烧刻数 = min(32000, 物品燃烧时间) / 2
     * → 每刻产 1 魔力 → 烧完再吃下一份。煤 1600 刻，所以一份煤烧 40 秒产 800 魔力。</p>
     */
    private void tickEndoflame(World world, Block block) {
        if (room() > 0 && this.burnTicks > 0) {
            this.burnTicks--;
            insert(1);
            return;
        }
        if (this.burnTicks > 0) {
            return;   // 缓冲满了，先别烧
        }
        // 找一份新燃料
        org.bukkit.entity.Item fuel = FlowerLogic.findFuelItem(world, block, 4.0);
        if (fuel == null) {
            return;
        }
        var stack = fuel.getItemStack();
        int burn = burnTimeOf(stack.getType());
        if (burn <= 0) {
            return;
        }
        this.burnTicks = Math.min(32000, burn) / 2;
        this.burningFuel = stack.getType().getKey().toString();
        world.spawnParticle(org.bukkit.Particle.LARGE_SMOKE, fuel.getLocation().add(0, .1, 0), 1, 0, 0, 0, 0);
        world.spawnParticle(org.bukkit.Particle.FLAME, fuel.getLocation(), 1, 0, 0, 0, 0);
        if (stack.getAmount() <= 1) {
            fuel.remove();
        } else {
            stack.setAmount(stack.getAmount() - 1);
            fuel.setItemStack(stack);
        }
        markChanged();
    }

    /** 常见燃料的燃烧刻数（和原版燃料表一致）。 */
    private static int burnTimeOf(org.bukkit.Material material) {
        return switch (material) {
            case COAL, CHARCOAL -> 1600;
            case COAL_BLOCK -> 16000;
            case LAVA_BUCKET -> 20000;
            case BLAZE_ROD -> 2400;
            case DRIED_KELP_BLOCK -> 4000;
            case OAK_PLANKS, SPRUCE_PLANKS, BIRCH_PLANKS, JUNGLE_PLANKS,
                 ACACIA_PLANKS, DARK_OAK_PLANKS, MANGROVE_PLANKS, CHERRY_PLANKS,
                 BAMBOO_PLANKS, OAK_LOG, SPRUCE_LOG, BIRCH_LOG, JUNGLE_LOG,
                 ACACIA_LOG, DARK_OAK_LOG, OAK_WOOD, SPRUCE_WOOD, BIRCH_WOOD -> 300;
            case STICK, OAK_SAPLING, SPRUCE_SAPLING, BIRCH_SAPLING,
                 JUNGLE_SAPLING, ACACIA_SAPLING, DARK_OAK_SAPLING -> 100;
            case WHITE_WOOL -> 100;
            default -> 0;
        };
    }

    /** 发射器来吸：最多拿走缓冲里现成的量。 */
    public long drain(long amount) {
        return extract(amount);
    }
}
