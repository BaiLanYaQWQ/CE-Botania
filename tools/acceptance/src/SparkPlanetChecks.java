package acceptance;

import net.bailanya.cebotania.bauble.TinyPlanet;
import net.bailanya.cebotania.block.ManaBursts;
import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.block.SparkChangerController;
import net.bailanya.cebotania.block.SparkNetwork;
import net.bailanya.cebotania.block.SparkUpgrades;
import net.bailanya.cebotania.block.TinyPlanetBlockController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static acceptance.BreweryChecks.click;
import static acceptance.DeviceChecks.dropCount;
import static acceptance.DeviceChecks.place;

/**
 * 第 5 批：魔力环绕器方块（tiny_planet_block）与火花工匠台（spark_changer）的验收。
 *
 * <p>覆盖：方块状态属性（waterlogged/powered）、方块环绕器登记/注销与脉冲偏转、
 * 工匠台右键存取、比较器输出（0 / 2..5）、红石上升沿交换且连续高电平不重复、
 * 同种升级件不交换、空位互换、拆方块掉落、区块卸载重载后工匠台与火花（重建）的升级件都不丢。</p>
 *
 * <p>建议主代理在 {@code AcceptanceProbe} 里接在 {@code SparkChecks} 之后调用
 * {@code SparkPlanetChecks.run(this, world, ...)}。</p>
 */
final class SparkPlanetChecks {

    /** 两个相邻区块，各 16 格对齐。区块 A 放基础检查，区块 B 做卸载重载。 */
    private static final int AX = -1392;
    private static final int AZ = 1360;
    private static final int BX = AX + 16;
    private static final int BZ = AZ;
    private static final int CHUNK_AX = AX >> 4;
    private static final int CHUNK_BX = BX >> 4;
    private static final int CHUNK_Z = AZ >> 4;

    static void run(JavaPlugin plugin, World world, Consumer<String> done) {
        var check = new SparkPlanetChecks(plugin, world, done);
        check.guard(check::start);
    }

    private final JavaPlugin plugin;
    private final World world;
    private final Consumer<String> done;
    private final int y;
    private BukkitServerPlayer ce;
    private boolean finished;

    private SparkPlanetChecks(JavaPlugin plugin, World world, Consumer<String> done) {
        this.plugin = plugin;
        this.world = world;
        this.done = done;
        this.y = world.getMaxHeight() - 24;
    }

    private void start() {
        try {
            ce = BreweryChecks.createPlayer(world);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("无法创建验收假玩家", failure);
        }
        ce.platformPlayer().getInventory().clear();
        world.addPluginChunkTicket(CHUNK_AX, CHUNK_Z, plugin);
        world.addPluginChunkTicket(CHUNK_BX, CHUNK_Z, plugin);
        later(2, this::phasePlanet);
    }

    // —— 阶段 1：魔力环绕器方块 ——

    private void phasePlanet() {
        var planetLoc = new Location(world, AX, y, AZ);
        var planet = place(planetLoc, "tiny_planet_block", TinyPlanetBlockController.class);
        require(planet != null, "tiny_planet_block 控制器缺失");
        var state = CraftEngineBlocks.getCustomBlockState(planetLoc.getBlock());
        require(state != null && !state.isEmpty(), "tiny_planet_block 不是 CE 方块");
        require(propertyValue(state, "waterlogged") instanceof Boolean, "tiny_planet_block 缺少 waterlogged 状态");
        require(Boolean.FALSE.equals(propertyValue(state, "waterlogged")),
                "tiny_planet_block waterlogged 默认应为 false");

        var center = new Location(world, AX + 0.5, y + 0.5, AZ + 0.5);
        var planets = new ArrayList<Location>();
        TinyPlanet.appendBlockCenters(planets);
        require(planets.stream().anyMatch(p -> samePoint(p, center)),
                "方块环绕器中心没有登记到 planets: " + planets);

        // 用一个真实的魔力脉冲验证方块环绕器走了 TinyPlanet 偏转路径：目标轨道的半径 1.5。
        var bursts = new ManaBursts();
        var start = center.clone().add(3.5, 0, 0);
        var source = new BlockPos(start.getBlockX(), start.getBlockY(), start.getBlockZ());
        require(bursts.launch(start, source, new Vector(0, 0, -1),
                net.bailanya.cebotania.block.SpreaderController.Variant.MANA, 160), "无法发射测试脉冲");
        bursts.tick(planets);
        // 脉冲头部光点被拉到轨道半径 1.5 处（尾迹依次落后 0.1），比对最近的那个。
        double nearest = Double.MAX_VALUE;
        double headDx = 0;
        double headDz = 0;
        int wisps = 0;
        for (var entity : world.getNearbyEntities(center, 3, 3, 3)) {
            if (!(entity instanceof TextDisplay display) || display.isPersistent()) {
                continue;
            }
            wisps++;
            double dx = display.getX() - center.getX();
            double dz = display.getZ() - center.getZ();
            require(dx > 0 && Math.abs(dz) < 0.02, "光点没有落在环绕轨道上: dx=" + dx + ", dz=" + dz);
            double dist = Math.hypot(dx, dz);
            if (dist < nearest) {
                nearest = dist;
                headDx = dx;
                headDz = dz;
            }
        }
        require(wisps > 0, "脉冲没有产生可见光点");
        require(Math.abs(nearest - 1.5) < 0.02,
                "方块环绕器没有把脉冲拉到轨道上: 最近距离=" + nearest + ", head=(" + headDx + "," + headDz + ")");
        bursts.clear();

        // 拆掉方块后应从 planets 登记里消失。
        require(CraftEngineBlocks.remove(planetLoc.getBlock(), false), "无法拆除 tiny_planet_block");
        later(2, () -> phasePlanetRemoved(center));
    }

    private void phasePlanetRemoved(Location center) {
        var planets = new ArrayList<Location>();
        TinyPlanet.appendBlockCenters(planets);
        require(planets.stream().noneMatch(p -> samePoint(p, center)),
                "拆除后方块环绕器仍在 planets: " + planets);
        plugin.getLogger().info("CE_ACCEPT TINY_PLANET_BLOCK waterlogged=true orbit_radius=1.5 removed=true");
        phaseChanger();
    }

    // —— 阶段 2：火花工匠台（同步步骤） ——

    private void phaseChanger() {
        int sx = AX + 8;
        int sz = AZ;
        var loc = new Location(world, sx, y, sz);
        var changer = place(loc, "spark_changer", SparkChangerController.class);
        require(changer != null, "spark_changer 控制器缺失");
        var state = CraftEngineBlocks.getCustomBlockState(loc.getBlock());
        require(state != null && !state.isEmpty(), "spark_changer 不是 CE 方块");
        require(propertyValue(state, "waterlogged") instanceof Boolean, "spark_changer 缺少 waterlogged 状态");
        require(propertyValue(state, "powered") instanceof Boolean, "spark_changer 缺少 powered 状态");

        require(changer.comparatorSignal() == 0, "空台比较器应为 0");

        // 空台 + 非升级件：不响应，保持默认交互。
        require(!click(ce, loc, new ItemStack(Material.STONE)), "空台不应接受石头");
        require(!changer.hasUpgrade() && changer.comparatorSignal() == 0, "石头不应进入台内");

        // 放入 dispersive：AUGMENT_ID=1 → 比较器输出 2。
        var dispersive = upgrade(SparkUpgrades.DISPERSIVE);
        require(click(ce, loc, dispersive), "无法放入 dispersive");
        require(idOf(changer.upgrade()).equals(SparkUpgrades.DISPERSIVE), "台内不是 dispersive");
        require(changer.comparatorSignal() == 2, "dispersive 比较器应为 2，实际 " + changer.comparatorSignal());
        require(ce.platformPlayer().getInventory().getItemInMainHand().isEmpty(), "放入后手里应少 1 个升级件");

        // 空手取出，物品回到玩家手里。
        ce.platformPlayer().getInventory().clear();
        require(click(ce, loc, ItemStack.empty()), "无法取出台内升级件");
        require(!changer.hasUpgrade() && changer.comparatorSignal() == 0, "取出后应空台");
        require(inventoryCount(SparkUpgrades.DISPERSIVE) == 1, "取出后玩家应得到 1 个 dispersive");

        // 放入 dominant：AUGMENT_ID=2 → 比较器 3。
        var dominant = upgrade(SparkUpgrades.DOMINANT);
        ce.platformPlayer().getInventory().clear();
        require(click(ce, loc, dominant), "无法放入 dominant");
        require(changer.comparatorSignal() == 3, "dominant 比较器应为 3");

        // 相邻（东侧）一个带 dispersive 的火花。
        var spark = SparkNetwork.spawn(world, sx + 1, y, sz, "acceptance");
        require(spark != null, "无法生成测试火花");
        SparkUpgrades.set(spark, upgrade(SparkUpgrades.DISPERSIVE));
        require(idOf(SparkUpgrades.get(spark)).equals(SparkUpgrades.DISPERSIVE), "火花升级件写入失败");

        var redstone = world.getBlockAt(sx - 1, y, sz);
        redstone.setType(Material.AIR, false);
        changer.serverTick(); // 低电平，先同步 powered=false
        boolean lowState = Boolean.FALSE.equals(
                propertyValue(CraftEngineBlocks.getCustomBlockState(loc.getBlock()), "powered"));
        require(lowState, "低电平时 powered 状态应为 false");

        // ——— 上升沿：台内 dominant 与火花 dispersive 互换 ———
        redstone.setType(Material.REDSTONE_BLOCK, false);
        changer.serverTick();
        changer.serverTick(); // 连续高电平：不重复交换
        require(idOf(changer.upgrade()).equals(SparkUpgrades.DISPERSIVE), "上升沿后台内应变成 spark 的 dispersive");
        require(idOf(SparkUpgrades.get(spark)).equals(SparkUpgrades.DOMINANT), "上升沿后火花应拿到 dominant");
        require(changer.comparatorSignal() == 2, "交换后比较器应跟随台内 dispersive → 2");
        require(Boolean.TRUE.equals(
                        propertyValue(CraftEngineBlocks.getCustomBlockState(loc.getBlock()), "powered")),
                "高电平时 powered 状态应为 true");

        // 连续高电平再 tick 若干次，状态不再变化。
        for (int i = 0; i < 3; i++) {
            changer.serverTick();
        }
        require(idOf(changer.upgrade()).equals(SparkUpgrades.DISPERSIVE)
                && idOf(SparkUpgrades.get(spark)).equals(SparkUpgrades.DOMINANT), "连续高电平不应再次交换");

        // ——— 低→高：火花与台内同种升级件时不交换 ———
        SparkUpgrades.set(spark, upgrade(SparkUpgrades.DISPERSIVE));
        redstone.setType(Material.AIR, false);
        changer.serverTick(); // 变低
        require(idOf(changer.upgrade()).equals(SparkUpgrades.DISPERSIVE), "变低不应交换");
        redstone.setType(Material.REDSTONE_BLOCK, false);
        changer.serverTick();
        require(idOf(changer.upgrade()).equals(SparkUpgrades.DISPERSIVE)
                && idOf(SparkUpgrades.get(spark)).equals(SparkUpgrades.DISPERSIVE), "同种升级件不应交换");

        // ——— 空台 + 有升级件的火花：上升沿把升级件取回台内 ———
        ce.platformPlayer().getInventory().clear();
        require(click(ce, loc, ItemStack.empty()), "无法清空台内升级件");
        redstone.setType(Material.AIR, false);
        changer.serverTick();
        redstone.setType(Material.REDSTONE_BLOCK, false);
        changer.serverTick();
        require(idOf(changer.upgrade()).equals(SparkUpgrades.DISPERSIVE), "空台应通过交换拿到火花的升级件");
        require(SparkUpgrades.get(spark) == null, "火花上的升级件应被换走");
        require(changer.comparatorSignal() == 2, "取回后比较器应为 2");

        // ——— 火花和台都无升级件：上升沿不产生任何物品 ———
        ce.platformPlayer().getInventory().clear();
        require(click(ce, loc, ItemStack.empty()), "无法再次清空台内升级件");
        redstone.setType(Material.AIR, false);
        changer.serverTick();
        redstone.setType(Material.REDSTONE_BLOCK, false);
        changer.serverTick();
        require(!changer.hasUpgrade() && SparkUpgrades.get(spark) == null, "两个空位不应凭空产生升级件");

        // 清理这组火花与红石。
        SparkNetwork.despawn(world, sx + 1, y, sz);
        redstone.setType(Material.AIR, false);

        // ——— 拆方块掉落台内升级件 ———
        int dropX = AX + 4;
        int dropZ = AZ + 4;
        var dropLoc = new Location(world, dropX, y, dropZ);
        var dropper = place(dropLoc, "spark_changer", SparkChangerController.class);
        require(dropper != null, "掉落测试台控制器缺失");
        require(click(ce, dropLoc, upgrade(SparkUpgrades.RECESSIVE)), "无法放入 recessive");
        require(dropper.comparatorSignal() == 4, "recessive 比较器应为 4");
        // 该位置没有红石邻居，先让 serverTick 同步低电平，避免拆除过程中的状态变化干扰。
        require(ce.platformPlayer().breakBlock(dropLoc.getBlock()), "无法拆除测试台");
        var dropCenter = new Location(world, dropX + 0.5, y + 0.5, dropZ + 0.5);
        require(dropCount(dropCenter, SparkUpgrades.RECESSIVE) == 1,
                "拆台应掉落 1 个 recessive，实际 " + dropCount(dropCenter, SparkUpgrades.RECESSIVE));

        // —— 区块 B：卸载重载持久化 ——
        later(2, this::phasePersistence);
    }

    // —— 阶段 3：区块 B 的卸载重载 ——

    private void phasePersistence() {
        var poolLoc = new Location(world, BX, y, BZ);
        var pool = place(poolLoc, "mana_pool", ManaPoolController.class);
        require(pool != null, "区块 B 魔力池控制器缺失");
        pool.installSpark();
        // 新生成的火花实体可能要等一 tick 才进入世界实体检索表，轮询等待。
        later(2, () -> phaseSparkReady(40));
    }

    private void phaseSparkReady(int remaining) {
        var spark = SparkNetwork.findAt(world, BX, y, BZ);
        if (spark == null) {
            require(remaining > 0, "魔力池火花未生成");
            later(1, () -> phaseSparkReady(remaining - 1));
            return;
        }
        SparkUpgrades.set(spark, upgrade(SparkUpgrades.ISOLATED));
        require(idOf(SparkUpgrades.get(spark)).equals(SparkUpgrades.ISOLATED), "火花 isolated 写入失败");

        var changerLoc = new Location(world, BX + 2, y, BZ);
        var changer = place(changerLoc, "spark_changer", SparkChangerController.class);
        require(changer != null, "区块 B 工匠台控制器缺失");
        require(click(ce, changerLoc, upgrade(SparkUpgrades.ISOLATED)), "无法向区块 B 工匠台放入升级件");
        require(idOf(changer.upgrade()).equals(SparkUpgrades.ISOLATED), "区块 B 工匠台内不是 isolated");

        // 区块 B 里也放一个方块环绕器，验证区块卸载/重载的登记生命周期。
        var planetLoc = new Location(world, BX + 4, y, BZ);
        var planet = place(planetLoc, "tiny_planet_block", TinyPlanetBlockController.class);
        require(planet != null, "区块 B 环绕器控制器缺失");
        var center = new Location(world, BX + 4.5, y + 0.5, BZ + 0.5);
        require(hasPlanetCenter(center), "区块 B 环绕器未登记");

        world.removePluginChunkTicket(CHUNK_AX, CHUNK_Z, plugin);
        world.removePluginChunkTicket(CHUNK_BX, CHUNK_Z, plugin);
        world.unloadChunkRequest(CHUNK_AX, CHUNK_Z);
        require(world.unloadChunkRequest(CHUNK_BX, CHUNK_Z), "服务器拒绝卸载区块 B");
        later(10, () -> checkUnloaded(40, center));
    }

    private void checkUnloaded(int remaining, Location center) {
        boolean loaded = world.isChunkLoaded(CHUNK_BX, CHUNK_Z);
        boolean sparkLoaded = SparkNetwork.findAt(world, BX, y, BZ) != null;
        if (loaded || sparkLoaded) {
            require(remaining > 0, "区块 B 未卸载: loaded=" + loaded + ", spark=" + sparkLoaded);
            later(10, () -> checkUnloaded(remaining - 1, center));
            return;
        }
        require(!hasPlanetCenter(center), "区块卸载后方块环绕器仍在 planets 登记里");
        world.addPluginChunkTicket(CHUNK_AX, CHUNK_Z, plugin);
        world.addPluginChunkTicket(CHUNK_BX, CHUNK_Z, plugin);
        later(2, () -> checkReloaded(60, center));
    }

    private void checkReloaded(int remaining, Location center) {
        var pool = controllerAt(BX, y, BZ, ManaPoolController.class);
        var changer = controllerAt(BX + 2, y, BZ, SparkChangerController.class);
        var spark = SparkNetwork.findAt(world, BX, y, BZ);
        if (pool == null || changer == null || spark == null) {
            require(remaining > 0, "区块重载后控制器/火花未恢复: pool=" + pool + ", changer=" + changer + ", spark=" + spark);
            later(2, () -> checkReloaded(remaining - 1, center));
            return;
        }
        require(hasPlanetCenter(center), "区块重载后方块环绕器未重新登记");
        require(changer.hasUpgrade() && idOf(changer.upgrade()).equals(SparkUpgrades.ISOLATED),
                "区块重载后工匠台内的升级件丢失: " + idOf(changer.upgrade()));
        require(changer.comparatorSignal() == 5, "区块重载后比较器应为 5");
        // 魔力池火花在卸载时被控制器删除、重载时重建（新实体）；升级件应由世界备份恢复。
        require(idOf(SparkUpgrades.get(spark)).equals(SparkUpgrades.ISOLATED),
                "区块重载后重建的火花升级件丢失");

        plugin.getLogger().info("CE_ACCEPT SPARK_PLANET spark_mode=interact,comparator,edge,no_repeat,same_skip,empty_swap,drop"
                + " upgrades=dispersive:1,dominant:2,recessive:3,isolated:4 comparator=0,2,3,4,5"
                + " reload_changer=true reload_spark_rebuilt=true planet_lifecycle=true");
        cleanup(BX, BZ, BX + 2, BZ, BX + 4, BZ);
        finish(null);
    }

    // —— 工具 ——

    private void cleanup(int poolX, int poolZ, int changerX, int changerZ, int planetX, int planetZ) {
        try {
            CraftEngineBlocks.remove(world.getBlockAt(poolX, y, poolZ), false);
            CraftEngineBlocks.remove(world.getBlockAt(changerX, y, changerZ), false);
            CraftEngineBlocks.remove(world.getBlockAt(planetX, y, planetZ), false);
        } catch (Throwable ignored) {
            // 清理失败不影响结果
        }
    }

    private static boolean hasPlanetCenter(Location center) {
        var planets = new ArrayList<Location>();
        TinyPlanet.appendBlockCenters(planets);
        return planets.stream().anyMatch(p -> samePoint(p, center));
    }

    private static boolean samePoint(Location a, Location b) {
        return a.getWorld() == b.getWorld()
                && Math.abs(a.getX() - b.getX()) < 1e-6
                && Math.abs(a.getY() - b.getY()) < 1e-6
                && Math.abs(a.getZ() - b.getZ()) < 1e-6;
    }

    private static ItemStack upgrade(String id) {
        var stack = BotaniaItems.create(id, 1);
        require(stack != null, "缺少升级件物品 " + id);
        return stack;
    }

    private static String idOf(ItemStack stack) {
        return stack == null ? "" : BotaniaItems.idOf(stack);
    }

    private int inventoryCount(String id) {
        int count = 0;
        for (var stack : ce.platformPlayer().getInventory().getContents()) {
            if (stack != null && BotaniaItems.isAny(stack, id)) {
                count += stack.getAmount();
            }
        }
        return count;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object propertyValue(ImmutableBlockState state, String name) {
        if (state == null) {
            return null;
        }
        try {
            Property property = state.getProperty(name);
            return property == null ? null : state.get(property);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private <T extends net.bailanya.cebotania.block.ManaBlockController> T controllerAt(int x, int z, Class<T> type) {
        return controllerAt(x, y, z, type);
    }

    private <T extends net.bailanya.cebotania.block.ManaBlockController> T controllerAt(int x, int blockY, int z, Class<T> type) {
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        var entity = storage == null ? null : storage.getBlockEntityAtIfLoaded(new BlockPos(x, blockY, z));
        return entity == null ? null : entity.controller.get(type, 0);
    }

    private void later(long ticks, Runnable step) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> guard(step), ticks);
    }

    private void guard(Runnable step) {
        try {
            step.run();
        } catch (Throwable failure) {
            finish(failure.toString());
        }
    }

    private void finish(String failure) {
        if (finished) {
            return;
        }
        finished = true;
        world.removePluginChunkTicket(CHUNK_AX, CHUNK_Z, plugin);
        world.removePluginChunkTicket(CHUNK_BX, CHUNK_Z, plugin);
        done.accept(failure);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
