package acceptance;

import net.bailanya.cebotania.block.FlowerController;
import net.bailanya.cebotania.flower.FlowerLogic;
import net.bailanya.cebotania.flower.GourmaryllisCycle;
import net.bailanya.cebotania.flower.MunchdewCycle;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

final class ThirdBatchFlowerChecks {
    private ThirdBatchFlowerChecks() {}

    private static void check(boolean ok, String detail) {
        if (!ok) throw new IllegalStateException("产魔花验收失败：" + detail);
    }

    static void run(World world) throws Exception {
        int y = world.getMaxHeight() - 44;
        gourmaryllis(world.getBlockAt(1800, y, 1608));
        munchdew(world.getBlockAt(1848, y, 1608));
        org.bukkit.Bukkit.getLogger().info("CE_ACCEPT GOURMARYLLIS_MUNCHDEW 彼方兰连击、重复、消化、存档，咀叶花范围、透气、冷却、容量通过");
    }

    private static Item drop(World world, Location center, Material material, int age) {
        var item = world.dropItem(center, new ItemStack(material));
        item.setVelocity(new org.bukkit.util.Vector());
        item.setGravity(false);
        if (age > 0) item.setTicksLived(age);
        return item;
    }

    private static void gourmaryllis(Block site) throws Exception {
        World world = site.getWorld();
        var center = site.getLocation().toCenterLocation();
        site.getRelative(0, -1, 0).setType(Material.DIRT, false);
        FlowerController flower = null;
        try {
            flower = DeviceChecks.place(site.getLocation(), "gourmaryllis", FlowerController.class);
            check(flower.capacity() == GourmaryllisCycle.CAPACITY && GourmaryllisCycle.CAPACITY == 18144, "彼方兰容量");
            var cycle = new GourmaryllisCycle();
            var stick = drop(world, center, Material.STICK, 1);
            var young = drop(world, center, Material.APPLE, 0);
            check(cycle.tick(site, 0, 0, 18144) == 0 && stick.isValid() && young.isValid(), "非食物或过新食物被吃");
            stick.remove();
            young.setTicksLived(1);
            check(cycle.tick(site, 1, 0, 18144) == 0 && !young.isValid(), "苹果未被吃");
            check(cycle.digestingMana() == 1120 && cycle.cooldown() == 40 && cycle.streakLength() == 0
                    && cycle.lastFoodCount() == 1, "苹果首吃状态 " + cycle.digestingMana());
            long[] time = {1};
            check(digest(cycle, site, time, 39) == 0, "苹果提前产魔");
            check(digest(cycle, site, time, 1) == 1120, "苹果产量");
            check(cycle.cooldown() == 0 && cycle.digestingMana() == 0, "苹果消化完状态");
            // 重复食物递减
            var apple2 = drop(world, center, Material.APPLE, 1);
            cycle.tick(site, ++time[0], 0, 18144);
            check(!apple2.isValid() && cycle.digestingMana() == 560 && cycle.lastFoodCount() == 2, "重复苹果未递减");
            check(digest(cycle, site, time, 40) == 560, "重复苹果产量");
            // 更换食物种类得 1.3 倍
            var beef = drop(world, center, Material.COOKED_BEEF, 1);
            cycle.tick(site, ++time[0], 0, 18144);
            check(cycle.digestingMana() == 4480 && cycle.cooldown() == 80 && cycle.streakLength() == 1
                    && cycle.lastFoodCount() == 1, "牛肉连击状态 " + cycle.digestingMana());
            // 消化中额外投食只会被消耗，不改变当前收益
            var extra = drop(world, center, Material.BREAD, 1);
            cycle.tick(site, ++time[0], 0, 18144);
            check(!extra.isValid() && cycle.digestingMana() == 4480 && cycle.cooldown() == 79, "消化中加餐改变了收益");
            check(digest(cycle, site, time, 79) == 4480, "牛肉产量");
            // 第三种食物（面包，营养 5）达到连击档位 2，倍率 1.3
            var bread = drop(world, center, Material.BREAD, 1);
            cycle.tick(site, ++time[0], 0, 18144);
            check(cycle.digestingMana() == 2275 && cycle.cooldown() == 50 && cycle.streakLength() == 2,
                    "第三种食物连击状态 " + cycle.digestingMana());
            check(digest(cycle, site, time, 50) == 2275, "第三种食物产量");
            // 历史出现过的苹果再次出现，返回上次位置 2，倍率 1.3
            var apple3 = drop(world, center, Material.APPLE, 1);
            cycle.tick(site, ++time[0], 0, 18144);
            check(cycle.digestingMana() == 1456 && cycle.streakLength() == 2, "历史苹果倍率 " + cycle.digestingMana());
            check(digest(cycle, site, time, 40) == 1456, "历史苹果产量");
            // 存档后历史连击仍然有效
            var tag = new CompoundTag();
            cycle.save(tag);
            var loaded = new GourmaryllisCycle();
            loaded.load(tag);
            check(loaded.streakLength() == cycle.streakLength() && loaded.digestingMana() == 0, "彼方兰存档字段");
            var apple4 = drop(world, center, Material.APPLE, 1);
            loaded.tick(site, ++time[0], 0, 18144);
            check(!apple4.isValid() && loaded.digestingMana() == 560 && loaded.lastFoodCount() == 2, "读取后连击历史丢失");
            // 控制器接入：放一个真实苹果让花在 40 刻内产出 1120
            var real = drop(world, center, Material.APPLE, 1);
            long produced = 0;
            for (int i = 0; i < 60 && produced == 0; i++) {
                long before = flower.mana();
                flower.serverTick();
                produced += flower.mana() - before;
            }
            check(!real.isValid() && produced == 1120, "彼方兰控制器产量 " + produced);
        } finally {
            world.getNearbyEntities(center, 3, 3, 3).stream().filter(e -> e instanceof Item).forEach(org.bukkit.entity.Entity::remove);
            CraftEngineBlocks.remove(site, false);
            site.getRelative(0, -1, 0).setType(Material.AIR, false);
        }
    }

    private static long digest(GourmaryllisCycle cycle, Block site, long[] time, int ticks) {
        long produced = 0;
        for (int i = 0; i < ticks; i++) produced += cycle.tick(site, ++time[0], 0, GourmaryllisCycle.CAPACITY);
        return produced;
    }

    private static void clearLeaves(Block site) {
        for (int dx = -9; dx <= 9; dx++) for (int dz = -9; dz <= 9; dz++) for (int dy = -1; dy <= 17; dy++) {
            Block b = site.getRelative(dx, dy, dz);
            if (Tag.LEAVES.isTagged(b.getType())) b.setType(Material.AIR, false);
        }
    }

    private static long phase(Block site) {
        long seed = FlowerLogic.seedAt(site.getX(), site.getY(), site.getZ());
        return Math.floorMod(-seed, 4L);
    }

    private static void munchdew(Block site) throws Exception {
        World world = site.getWorld();
        site.getRelative(0, -1, 0).setType(Material.DIRT, false);
        FlowerController flower = null;
        try {
            flower = DeviceChecks.place(site.getLocation(), "munchdew", FlowerController.class);
            check(flower.capacity() == MunchdewCycle.CAPACITY && MunchdewCycle.CAPACITY == 10000, "咀叶花容量");
            clearLeaves(site);
            long t = phase(site);
            // 每 4 刻更新、单叶 160
            var cycle = new MunchdewCycle();
            var leaf = site.getRelative(2, 1, 1);
            leaf.setType(Material.OAK_LEAVES, false);
            check(cycle.tick(site, t + 1, 0, 10000) == 0 && leaf.getType() == Material.OAK_LEAVES, "非更新刻吃叶");
            check(cycle.tick(site, t + 4, 0, 10000) == 160 && leaf.getType() == Material.AIR, "咀叶花未吃叶");
            // 被六面包围的叶不吃
            var buried = site.getRelative(-2, 1, 1);
            buried.setType(Material.OAK_LEAVES, false);
            List<Block> shell = java.util.Arrays.stream(new BlockFace[]{BlockFace.UP, BlockFace.DOWN,
                    BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST})
                    .map(buried::getRelative).toList();
            shell.forEach(b -> b.setType(Material.STONE, false));
            var buriedCycle = new MunchdewCycle();
            check(buriedCycle.tick(site, t + 8, 0, 10000) == 0 && buried.getType() == Material.OAK_LEAVES, "吃了被包围的叶");
            shell.forEach(b -> b.setType(Material.AIR, false));
            check(buriedCycle.tick(site, t + 12, 0, 10000) == 160 && buried.getType() == Material.AIR, "透气叶未吃");
            // 范围探测
            record Pos(int dx, int dy, int dz, boolean hit) {}
            for (var p : List.of(new Pos(8, 0, 0, true), new Pos(-8, 0, 8, true), new Pos(0, 16, 0, true),
                    new Pos(9, 0, 0, false), new Pos(0, 17, 0, false), new Pos(0, -1, 0, false))) {
                clearLeaves(site);
                var probe = site.getRelative(p.dx(), p.dy(), p.dz());
                var previous = probe.getType();
                if (p.dy() == -1) probe.getRelative(0, -1, 0).setType(Material.STONE, false);
                probe.setType(Material.OAK_LEAVES, false);
                var probeCycle = new MunchdewCycle();
                long gained = probeCycle.tick(site, t + 16, 0, 10000);
                check(gained == (p.hit() ? 160 : 0) && (probe.getType() == Material.AIR) == p.hit(),
                        "范围边界 " + p + " 实际 " + gained);
                if (probe.getType() == Material.OAK_LEAVES) probe.setType(previous, false);
                if (p.dy() == -1) {
                    probe.getRelative(0, -1, 0).setType(Material.AIR, false);
                    site.getRelative(0, -1, 0).setType(Material.DIRT, false);
                }
            }
            clearLeaves(site);
            // 余量不足不进食
            leaf.setType(Material.OAK_LEAVES, false);
            var lowCycle = new MunchdewCycle();
            check(lowCycle.tick(site, t + 20, 10000 - 159, 10000) == 0 && leaf.getType() == Material.OAK_LEAVES, "余量不足仍吃叶");
            check(lowCycle.tick(site, t + 24, 0, 10000) == 160 && leaf.getType() == Material.AIR, "补足余量后未吃叶");
            // 中断后冷却 1600 刻
            var coolCycle = new MunchdewCycle();
            leaf.setType(Material.OAK_LEAVES, false);
            check(coolCycle.tick(site, t + 28, 0, 10000) == 160, "冷却前未吃叶");
            check(coolCycle.tick(site, t + 32, 0, 10000) == 0 && coolCycle.cooldown() == 1600, "中断未设冷却");
            leaf.setType(Material.OAK_LEAVES, false);
            for (int i = 0; i < 1600; i++) {
                check(coolCycle.tick(site, t + 33 + i, 0, 10000) == 0, "冷却中仍产魔");
            }
            check(leaf.getType() == Material.OAK_LEAVES && coolCycle.cooldown() == 0, "冷却期间吃了叶");
            check(coolCycle.tick(site, t + 32 + 1600 + 4, 0, 10000) == 160 && leaf.getType() == Material.AIR, "冷却结束未吃叶");
            // 存档
            var tag = new CompoundTag();
            coolCycle.save(tag);
            var restored = new MunchdewCycle();
            restored.load(tag);
            check(restored.cooldown() == coolCycle.cooldown() && restored.generating() == coolCycle.generating(), "咀叶花存档");
            clearLeaves(site);
        } finally {
            clearLeaves(site);
            CraftEngineBlocks.remove(site, false);
            site.getRelative(0, -1, 0).setType(Material.AIR, false);
        }
    }

    /** 用真实服务器刻验证咀叶花控制器接入（区块强加载，无需玩家）。 */
    static void liveMunchdew(JavaPlugin plugin, World world, Runnable next, java.util.function.Consumer<String> fail) {
        var site = world.getBlockAt(1848, world.getMaxHeight() - 44, 1656);
        site.getChunk().setForceLoaded(true);
        site.getRelative(0, -1, 0).setType(Material.DIRT, false);
        var flower = DeviceChecks.place(site.getLocation(), "munchdew", FlowerController.class);
        clearLeaves(site);
        var leaf = site.getRelative(2, 1, 1);
        leaf.setType(Material.OAK_LEAVES, false);
        long start = world.getGameTime();
        new org.bukkit.scheduler.BukkitRunnable() {
            @Override public void run() {
                try {
                    if (flower.mana() >= 160) {
                        check(leaf.getType() == Material.AIR, "咀叶花产魔但叶未消失");
                        cleanup();
                        plugin.getLogger().info("CE_ACCEPT LIVE_MUNCHDEW 真实刻吃掉树叶并通过控制器产魔 160");
                        liveParticleFlowers(plugin, world, next, fail);
                    } else if (world.getGameTime() - start > 80) {
                        cleanup();
                        fail.accept("咀叶花真实刻未在预期时间内产魔");
                    }
                } catch (Throwable error) {
                    cleanup();
                    fail.accept(error.toString());
                }
            }
            private void cleanup() {
                cancel();
                clearLeaves(site);
                CraftEngineBlocks.remove(site, false);
                site.getRelative(0, -1, 0).setType(Material.AIR, false);
                site.getChunk().setForceLoaded(false);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** 用真实服务器刻验证火红莲（物品年龄 60）与水绣球（周期相位）的控制器及粒子。 */
    static void liveParticleFlowers(JavaPlugin plugin, World world, Runnable next,
                                    java.util.function.Consumer<String> fail) {
        int y = world.getMaxHeight() - 44;
        var endo = world.getBlockAt(1896, y, 1608);
        var hydro = world.getBlockAt(1896, y, 1656);
        endo.getChunk().setForceLoaded(true);
        hydro.getChunk().setForceLoaded(true);
        endo.getRelative(0, -1, 0).setType(Material.DIRT, false);
        hydro.getRelative(0, -1, 0).setType(Material.DIRT, false);
        var endoFlower = DeviceChecks.place(endo.getLocation(), "endoflame", FlowerController.class);
        var hydroFlower = DeviceChecks.place(hydro.getLocation(), "hydroangeas", FlowerController.class);
        var coal = world.dropItem(endo.getLocation().toCenterLocation(), new ItemStack(Material.COAL));
        coal.setVelocity(new org.bukkit.util.Vector());
        coal.setGravity(false);
        coal.setTicksLived(60);
        var water = hydro.getRelative(1, 0, 0);
        water.setType(Material.WATER, false);
        long start = world.getGameTime();
        new org.bukkit.scheduler.BukkitRunnable() {
            @Override public void run() {
                try {
                    boolean endoOk = endoFlower.mana() > 0, hydroOk = hydroFlower.mana() > 0;
                    if (endoOk && hydroOk) {
                        check(!coal.isValid(), "火红莲未吃掉寿命足够的煤");
                        check(sprites(endo, 0x785000), "火红莲花色粒子未生成");
                        check(sprites(hydro, 0x0D0DB3), "水绣球水色粒子未生成");
                        cleanup();
                        plugin.getLogger().info("CE_ACCEPT LIVE_FLOWER_FX endoflame_mana=" + endoFlower.mana()
                                + " hydro_mana=" + hydroFlower.mana() + " 粒子与真实刻周期通过");
                        next.run();
                    } else if (world.getGameTime() - start > 80) {
                        cleanup();
                        fail.accept("火红莲/水绣球未在 80 刻内产生魔力或粒子，endo=" + endoFlower.mana()
                                + " hydro=" + hydroFlower.mana());
                    }
                } catch (Throwable error) {
                    cleanup();
                    fail.accept(error.toString());
                }
            }
            private void cleanup() {
                cancel();
                if (coal.isValid()) coal.remove();
                water.setType(Material.AIR, false);
                CraftEngineBlocks.remove(endo, false);
                CraftEngineBlocks.remove(hydro, false);
                endo.getRelative(0, -1, 0).setType(Material.AIR, false);
                hydro.getRelative(0, -1, 0).setType(Material.AIR, false);
                endo.getChunk().setForceLoaded(false);
                hydro.getChunk().setForceLoaded(false);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private static boolean sprites(Block site, int color) {
        return site.getWorld().getNearbyEntitiesByType(org.bukkit.entity.TextDisplay.class,
                site.getLocation().toCenterLocation(), 1.2).stream()
                .anyMatch(sprite -> sprite.isValid() && sprite.text().color().value() == color);
    }
}
