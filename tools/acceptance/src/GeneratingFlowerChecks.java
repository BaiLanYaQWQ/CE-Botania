package acceptance;

import net.bailanya.cebotania.block.FlowerController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockHitResult;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Cake;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

final class GeneratingFlowerChecks {
    private GeneratingFlowerChecks() {}

    static void run(World world) throws Exception {
        int y = world.getMaxHeight() - 44;
        spectrolus(world.getBlockAt(1608, y, 1608));
        entropinnyum(world.getBlockAt(1656, y, 1608));
        fuelFluid(world.getBlockAt(1752, y, 1608));
        org.bukkit.Bukkit.getLogger().info("CE_ACCEPT GENERATING_FLOWERS 斑斓花颜色循环、存档、拆放、羊，热爆花引信、范围、流体、缓存通过");
    }

    private static FlowerController place(Block site, String id) {
        site.getRelative(0, -1, 0).setType(Material.DIRT, false);
        return DeviceChecks.place(site.getLocation(), id, FlowerController.class);
    }

    private static void remove(Block site) {
        CraftEngineBlocks.remove(site, false);
        site.getRelative(0, -1, 0).setType(Material.AIR, false);
    }

    private static void spectrolus(Block site) throws Exception {
        var world = site.getWorld();
        // 固定上游 ColorHelper.supportedColors 顺序与枚举声明顺序不同。
        var colors = new ArrayList<>(List.of(DyeColor.WHITE, DyeColor.LIGHT_GRAY, DyeColor.GRAY,
                DyeColor.BLACK, DyeColor.BROWN, DyeColor.RED, DyeColor.ORANGE, DyeColor.YELLOW,
                DyeColor.LIME, DyeColor.GREEN, DyeColor.CYAN, DyeColor.LIGHT_BLUE, DyeColor.BLUE,
                DyeColor.PURPLE, DyeColor.MAGENTA, DyeColor.PINK));
        Collections.shuffle(colors, new Random(world.getSeed()));
        var wool = site.getRelative(-1, 0, 0);
        var flower = place(site, "spectrolus");
        try {
            check(flower.capacity() == 16000 && flower.nextWool(world) == colors.getFirst(), "默认颜色或容量");
            wool.setType(Material.RED_WOOL, false);
            for (int i = 0; i < 20; i++) flower.serverTick();
            check(wool.getType() == Material.RED_WOOL && flower.mana() == 0, "误拆建筑羊毛");
            var outside = dropWool(site, 2, colors.getFirst());
            flower.serverTick();
            check(outside.isValid() && flower.mana() == 0, "范围外羊毛被吞");
            outside.remove();
            var wrong = dropWool(site, 1, colors.get(1));
            flower.serverTick();
            check(!wrong.isValid() && flower.mana() == 0 && flower.nextWool(world) == colors.getFirst(), "错色计分或推进");
            for (int i = 0; i < colors.size(); i++) {
                var stack = dropWool(site, 1, colors.get(i));
                flower.serverTick();
                check(!stack.isValid() && flower.mana() == 1200, "整堆羊毛应只算一次，颜色 " + colors.get(i));
                check(flower.nextWool(world) == colors.get((i + 1) % colors.size()), "颜色循环第 " + i + " 步");
                if (i == 3) {
                    var saved = new CompoundTag();
                    flower.saveCustomData(saved);
                    CraftEngineBlocks.remove(site, false);
                    flower = place(site, "spectrolus");
                    flower.loadCustomData(saved);
                    check(flower.nextWool(world) == colors.get(4) && flower.mana() == 1200, "重建控制器丢失颜色或魔力");
                }
                flower.drain(1200);
            }
            var adjacent = sheep(site.getRelative(1, 0, 0), colors.getFirst(), false, false);
            flower.serverTick();
            check(!adjacent.isDead() && flower.mana() == 0, "相邻未进入花格的羊被吞");
            adjacent.remove();
            checkSheep(site, flower, colors.get(2), false, false, 0, colors.getFirst());
            checkSheep(site, flower, colors.getFirst(), false, true, 0, colors.getFirst());
            checkSheep(site, flower, colors.getFirst(), false, false, 5000, colors.get(1));
            checkSheep(site, flower, colors.get(1), true, false, 1, colors.get(2));
            flower.insert(16000);
            dropWool(site, 1, colors.get(2));
            flower.serverTick();
            check(flower.mana() == 16000 && flower.nextWool(world) == colors.get(3), "满魔未推进颜色");
            replant(site, colors.get(3));
        } finally {
            world.getNearbyEntities(site.getLocation().toCenterLocation(), 3, 2, 3).stream()
                    .filter(e -> e instanceof Sheep || e instanceof Item || e instanceof ExperienceOrb).forEach(Entity::remove);
            wool.setType(Material.AIR, false);
            remove(site);
        }
    }

    private static void replant(Block site, DyeColor expected) throws Exception {
        var world = site.getWorld();
        var ce = BreweryChecks.createPlayer(world);
        var player = ce.platformPlayer();
        check(player.breakBlock(site), "斑斓花采收");
        var drops = world.getNearbyEntitiesByType(Item.class, site.getLocation().toCenterLocation(), 1.5).stream()
                .filter(i -> BotaniaItems.isAny(i.getItemStack(), "botania:spectrolus")).toList();
        check(drops.size() == 1, "斑斓花掉落数量 " + drops.size());
        var stack = drops.getFirst().getItemStack();
        drops.getFirst().remove();
        check(stack.getPersistentDataContainer().has(new org.bukkit.NamespacedKey("cebotania", "next_color")), "掉落丢失颜色");
        player.getInventory().setItemInMainHand(stack);
        var pos = new BlockPos(site.getX(), site.getY(), site.getZ());
        var hit = new BlockHitResult(new Vec3d(site.getX() + .5, site.getY(), site.getZ() + .5), Direction.UP,
                new BlockPos(site.getX(), site.getY() - 1, site.getZ()), false);
        var ctx = new UseOnContext(BukkitAdaptor.adapt(world), ce, InteractionHand.MAIN_HAND,
                BukkitAdaptor.adapt(player.getInventory().getItemInMainHand()), hit);
        check(CraftEngineItems.byId("botania:spectrolus").behavior().useOnBlock(ctx).success(), "斑斓花重新放置");
        var restored = BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(pos).controller.get(FlowerController.class, 0);
        check(restored.nextWool(world) == expected && restored.mana() == 0, "拆放未保留颜色或复制魔力");
    }

    private static Item dropWool(Block site, int x, DyeColor color) {
        var stack = ItemStack.of(Material.valueOf(color.name() + "_WOOL"), 8);
        var item = site.getWorld().dropItem(site.getRelative(x, 0, 0).getLocation().toCenterLocation(), stack);
        item.setTicksLived(20);
        return item;
    }

    private static Sheep sheep(Block site, DyeColor color, boolean baby, boolean sheared) {
        return site.getWorld().spawn(site.getLocation().add(.5, 0, .5), Sheep.class, s -> {
            s.setAI(false);
            if (baby) s.setBaby(); else s.setAdult();
            s.setColor(color);
            s.setSheared(sheared);
        });
    }

    private static void checkSheep(Block site, FlowerController flower, DyeColor color, boolean baby,
                                   boolean sheared, long mana, DyeColor next) {
        var sheep = sheep(site, color, baby, sheared);
        flower.serverTick();
        check((sheep.isDead() || !sheep.isValid()) && flower.mana() == mana && flower.nextWool(site.getWorld()) == next,
                "羊结算错误，颜色 " + color + " 幼羊 " + baby + " 剪毛 " + sheared + " 实际魔力 " + flower.mana());
        flower.drain(flower.mana());
        site.getWorld().getNearbyEntitiesByType(Item.class, site.getLocation().toCenterLocation(), 2).forEach(Item::remove);
    }

    static void liveTnt(org.bukkit.plugin.java.JavaPlugin plugin, World world, Runnable next, java.util.function.Consumer<String> fail) throws ReflectiveOperationException {
        var site = world.getBlockAt(1656, world.getMaxHeight() - 44, 1608);
        site.getChunk().setForceLoaded(true);
        // RedVein 在没有玩家的强加载区块也可能暂停实体。让假人保持测试区活跃。
        var creator = Class.forName("org.leavesmc.leaves.entity.bot.BotCreator");
        var factory = creator.getMethod("of", String.class, Location.class)
                .invoke(null, "CeTntCheck", site.getLocation().add(.5, 1, .5));
        var bot = (org.bukkit.entity.Player) creator.getMethod("spawn").invoke(factory);
        check(bot != null, "无法激活 TNT 测试区块");
        var flower = place(site, "entropinnyum");
        var tnt = world.spawn(site.getLocation().add(2.5, .2, .5), TNTPrimed.class, e -> {
            e.setGravity(false);
            e.setVelocity(new org.bukkit.util.Vector());
            e.setYield(0);
            e.setFuseTicks(8);
        });
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            try {
                testReload(plugin);
            } catch (Throwable failure) {
                if (tnt.isValid()) tnt.remove();
                remove(site);
                site.getChunk().setForceLoaded(false);
                try {
                    Class.forName("org.leavesmc.leaves.entity.bot.Bot").getMethod("remove", boolean.class).invoke(bot, false);
                } catch (ReflectiveOperationException ignored) { }
                fail.accept(failure.toString());
                return;
            }
            boolean ok = !tnt.isValid() && flower.mana() == 6500;
            String details = " 引信=" + tnt.getFuseTicks() + " 存活=" + tnt.isValid() + " 花刻=" + flower.ticks() + " 魔力=" + flower.mana();
            if (tnt.isValid()) tnt.remove();
            remove(site);
            site.getChunk().setForceLoaded(false);
            try {
                Class.forName("org.leavesmc.leaves.entity.bot.Bot").getMethod("remove", boolean.class).invoke(bot, false);
            } catch (ReflectiveOperationException ex) { fail.accept(ex.toString()); return; }
            if (!ok) { fail.accept("热爆花自然倒计时未吸收 TNT" + details); return; }
            plugin.getLogger().info("CE_ACCEPT LIVE_TNT 自然引信倒计时吸收通过");
            kekimurus(plugin, world.getBlockAt(1704, world.getMaxHeight() - 44, 1608),
                    () -> ThirdBatchFlowerChecks.liveMunchdew(plugin, world, next, fail), fail);
        }, 30L);
    }

    /** 通过控制台执行 /botania reload，验证热重载后热爆花开关即时生效。 */
    private static void testReload(org.bukkit.plugin.java.JavaPlugin plugin) {
        var botania = (org.bukkit.plugin.java.JavaPlugin) org.bukkit.Bukkit.getPluginManager().getPlugin("CeBotania");
        check(botania != null, "无法找到 CeBotania 插件");
        final String key = "flowers.entropinnyum.penalize_duplicated_tnt";
        boolean old = botania.getConfig().getBoolean(key, true);
        try {
            botania.getConfig().set(key, false);
            botania.saveConfig();
            check(org.bukkit.Bukkit.dispatchCommand(org.bukkit.Bukkit.getConsoleSender(), "botania reload"),
                    "reload 命令无法执行");
            check(!net.bailanya.cebotania.flower.Entropinnyum.isPenalizeDuplicated(), "reload 未关闭惩罚");
            botania.getConfig().set(key, true);
            botania.saveConfig();
            check(org.bukkit.Bukkit.dispatchCommand(org.bukkit.Bukkit.getConsoleSender(), "botania reload"),
                    "reload 命令无法执行");
            check(net.bailanya.cebotania.flower.Entropinnyum.isPenalizeDuplicated(), "reload 未开启惩罚");
            plugin.getLogger().info("CE_ACCEPT RELOAD /botania reload 配置热重载通过");
        } finally {
            botania.getConfig().set(key, old);
            botania.saveConfig();
            org.bukkit.Bukkit.dispatchCommand(org.bukkit.Bukkit.getConsoleSender(), "botania reload");
        }
    }

    private static void entropinnyum(Block site) {
        var flower = place(site, "entropinnyum");
        var wet = site.getRelative(2, 0, 0);
        try {
            check(flower.capacity() == 6500, "热爆花容量");
            checkTnt(flower, site.getRelative(1, 0, 0), 2, false);
            checkTnt(flower, site.getRelative(13, 0, 0), 1, false);
            wet.setType(Material.WATER, false);
            checkTnt(flower, wet, 1, false);
            var slab = (org.bukkit.block.data.Waterlogged) Material.STONE_SLAB.createBlockData();
            slab.setWaterlogged(true);
            wet.setBlockData(slab, false);
            checkTnt(flower, wet, 1, false);
            wet.setType(Material.AIR, false);
            flower.insert(1);
            checkTnt(flower, site.getRelative(1, 0, 0), 1, false);
            flower.drain(1);
            checkTnt(flower, site.getRelative(12, 0, 0), 1, true);
            flower.drain(6500);
            var marked = site.getWorld().spawn(site.getLocation().add(.5, 0, .5), TNTPrimed.class, e -> {
                e.setFuseTicks(1);
                e.getPersistentDataContainer().set(new org.bukkit.NamespacedKey("cebotania", "unethical_tnt"),
                        org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
            });
            flower.serverTick();
            check(!marked.isValid() && flower.mana() == 3, "异常来源 TNT 产量");
            flower.drain(3);
            net.bailanya.cebotania.flower.Entropinnyum.setPenalizeDuplicated(false);
            try {
                var free = site.getWorld().spawn(site.getLocation(), TNTPrimed.class, t -> {
                    t.setFuseTicks(1);
                    t.getPersistentDataContainer().set(new org.bukkit.NamespacedKey("cebotania", "unethical_tnt"),
                            org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
                });
                flower.serverTick();
                check(!free.isValid() && flower.mana() == 6500, "关闭惩罚后未按 6500 结算");
            } finally {
                net.bailanya.cebotania.flower.Entropinnyum.setPenalizeDuplicated(true);
            }
            flower.drain(6500);
            var a = site.getWorld().spawn(site.getLocation(), TNTPrimed.class, t -> t.setFuseTicks(1));
            var b = site.getWorld().spawn(site.getLocation().add(1, 0, 0), TNTPrimed.class, t -> t.setFuseTicks(1));
            flower.serverTick();
            check(a.isValid() != b.isValid() && flower.mana() == 6500, "同刻只能吸收一枚 TNT");
            if (a.isValid()) a.remove();
            if (b.isValid()) b.remove();
        } finally {
            wet.setType(Material.AIR, false);
            remove(site);
        }
    }

    private static void fuelFluid(Block site) throws Exception {
        var world = site.getWorld();
        var center = site.getLocation().toCenterLocation();
        site.getRelative(0, -1, 0).setType(Material.DIRT, false);
        try {
            // 原版熔炉燃料与筛选
            check(net.bailanya.cebotania.flower.FurnaceFuel.burnTime(new ItemStack(Material.COAL)) == 1600, "煤燃烧时长");
            check(net.bailanya.cebotania.flower.FurnaceFuel.burnTime(new ItemStack(Material.BLAZE_ROD)) == 2400, "烈焰棒燃烧时长");
            check(net.bailanya.cebotania.flower.FurnaceFuel.burnTime(new ItemStack(Material.STICK)) == 100, "木棍燃烧时长");
            check(net.bailanya.cebotania.flower.FurnaceFuel.burnTime(new ItemStack(Material.BAMBOO)) == 50, "竹子燃烧时长");
            check(net.bailanya.cebotania.flower.FurnaceFuel.burnTime(new ItemStack(Material.DIAMOND)) == 0, "非燃料");
            check(net.bailanya.cebotania.flower.FurnaceFuel.hasCraftingRemainder(new ItemStack(Material.LAVA_BUCKET)), "岩浆桶余物");
            check(!net.bailanya.cebotania.flower.FurnaceFuel.hasCraftingRemainder(new ItemStack(Material.COAL)), "煤无误判余物");
            check(net.bailanya.cebotania.flower.FurnaceFuel.isIgnoredByEndoflame(BotaniaItems.create("botania:exoflame")), "驱火者过滤");
            check(net.bailanya.cebotania.flower.FurnaceFuel.isIgnoredByEndoflame(BotaniaItems.create("botania:mana_spreader")), "发射器过滤");

            // 火红莲：容量、寿命、燃烧与冷却
            var flower = DeviceChecks.place(site.getLocation(), "endoflame", FlowerController.class);
            var cycle = new net.bailanya.cebotania.flower.EndoflameCycle();
            check(flower.capacity() == 300, "火红莲容量");
            var coal = world.dropItem(center, new ItemStack(Material.COAL));
            coal.setVelocity(new org.bukkit.util.Vector());
            coal.setTicksLived(59);
            check(cycle.tick(site, 0, 0, 300) == 0 && coal.isValid(), "未到 60 刻就吃燃料");
            coal.setTicksLived(60);
            check(cycle.tick(site, 0, 0, 300) == 0 && !coal.isValid(), "火红莲未吃煤");
            check(cycle.burnTime() == 800, "煤燃烧刻数应为 800，实际 " + cycle.burnTime());
            long mana = 0; int produced = 0;
            for (long t = 1; t <= 800; t++) {
                long gain = cycle.tick(site, t, mana, 300);
                mana += gain;
                if (gain > 0) produced++;
            }
            check((produced == 399 || produced == 400) && mana == produced * 3L, "火红莲煤产量 " + produced + "x" + mana);
            check(cycle.cooldownTime() == 40, "火红莲冷却应为 40");
            var next = world.dropItem(center, new ItemStack(Material.COAL));
            next.setVelocity(new org.bukkit.util.Vector());
            next.setTicksLived(60);
            for (long t = 801; t <= 839; t++) {
                cycle.tick(site, t, 0, 300);
                check(next.isValid(), "冷却期间吃掉燃料");
            }
            cycle.tick(site, 840, 0, 300);
            check(!next.isValid() && cycle.burnTime() == 800, "冷却结束后未吃燃料");

            // 满魔不吃新燃料，但仍消耗当前燃时
            var second = world.dropItem(center, new ItemStack(Material.COAL));
            second.setTicksLived(60);
            int beforeBurn = cycle.burnTime();
            long atFull = cycle.tick(site, 841, 300, 300);
            check((atFull == 0 || atFull == 3) && cycle.burnTime() == beforeBurn - 1 && second.isValid(), "满魔燃烧错误");
            check(cycle.tick(site, 842, 300, 300) <= 3, "满魔截断由调用方处理");
            second.remove();

            // 菌丝土/灰化土延迟
            var mycelium = new ItemStack(Material.COAL);
            site.getRelative(0, -1, 0).setType(Material.MYCELIUM, false);
            check(net.bailanya.cebotania.flower.FurnaceFuel.modulatedDelay(site) == 10, "菌丝土延迟");
            var delayed = world.dropItem(center, new ItemStack(Material.COAL));
            delayed.setTicksLived(69);
            var fresh = new net.bailanya.cebotania.flower.EndoflameCycle();
            check(fresh.tick(site, 0, 0, 300) == 0 && delayed.isValid(), "菌丝土未增加延迟");
            delayed.setTicksLived(70);
            fresh.tick(site, 0, 0, 300);
            check(!delayed.isValid(), "菌丝土延迟后未吃");
            site.getRelative(0, -1, 0).setType(Material.DIRT, false);

            // 过滤：发射器物品与带余物岩浆桶不会被吃，烈焰棒可以
            var ignored = world.dropItem(center, BotaniaItems.create("botania:mana_spreader"));
            ignored.setTicksLived(100);
            var bucket = world.dropItem(center, new ItemStack(Material.LAVA_BUCKET));
            bucket.setTicksLived(100);
            var rod = world.dropItem(center, new ItemStack(Material.BLAZE_ROD));
            rod.setTicksLived(100);
            var filtered = new net.bailanya.cebotania.flower.EndoflameCycle();
            filtered.tick(site, 0, 0, 300);
            check(ignored.isValid() && bucket.isValid() && !rod.isValid(), "火红莲燃料过滤错误");
            check(filtered.burnTime() == 1200, "烈焰棒燃时 " + filtered.burnTime());
            ignored.remove(); bucket.remove();

            // 水绣球：消耗单水源并按 3 刻间隔产魔
            CraftEngineBlocks.remove(site, false);
            var hydroFlower = DeviceChecks.place(site.getLocation(), "hydroangeas", FlowerController.class);
            check(hydroFlower.capacity() == 150, "水绣球容量");
            var water = site.getRelative(1, 0, 0);
            water.setType(Material.WATER, false);
            var hydro = new net.bailanya.cebotania.flower.FluidFlowerGenerator(
                    net.bailanya.cebotania.flower.FluidFlowerGenerator.Kind.WATER);
            check(hydro.tick(site, 0, 0, 150) == 0 && water.isEmpty(), "水绣球未消耗单水源");
            check(hydro.burnTime() >= 39 && hydro.burnTime() <= 41, "水绣球燃时 " + hydro.burnTime());
            int burn = hydro.burnTime();
            long seed = net.bailanya.cebotania.flower.FlowerLogic.seedAt(site.getX(), site.getY(), site.getZ());
            int expected = 0;
            for (int t = 1; t <= burn; t++) {
                long gain = hydro.tick(site, t, 0, 150);
                if ((t + seed) % 3 == 0) expected++;
                check(gain == ((t + seed) % 3 == 0 ? 1 : 0), "水绣球周期产量不符 t=" + t);
            }
            check(expected > 0, "水绣球未产魔");
            // 同一层 3×3 对角的水源也可使用
            var diag = site.getRelative(-1, 0, -1);
            diag.setType(Material.WATER, false);
            var hydro2 = new net.bailanya.cebotania.flower.FluidFlowerGenerator(
                    net.bailanya.cebotania.flower.FluidFlowerGenerator.Kind.WATER);
            hydro2.tick(site, 0, 0, 150);
            check(diag.isEmpty(), "水绣球未识别同层对角水源");
            // 上一层的水不会使用
            var above = site.getRelative(0, 1, 0);
            above.setType(Material.WATER, false);
            var hydro3 = new net.bailanya.cebotania.flower.FluidFlowerGenerator(
                    net.bailanya.cebotania.flower.FluidFlowerGenerator.Kind.WATER);
            hydro3.tick(site, 0, 0, 150);
            check(above.getType() == Material.WATER, "水绣球使用了上一层的水");
            above.setType(Material.AIR, false);
            // 2×2 无限水判定
            var a = site.getRelative(10, 0, 10);
            var b = site.getRelative(11, 0, 10);
            var c = site.getRelative(10, 0, 11);
            var d = site.getRelative(11, 0, 11);
            for (var block : List.of(a, b, c, d)) {
                block.getRelative(0, -1, 0).setType(Material.STONE, false);
                block.setType(Material.WATER, false);
            }
            for (var block : List.of(a, b, c, d)) {
                check(net.bailanya.cebotania.flower.FluidFlowerGenerator.isRenewableSource(block), "2×2 无限水应为可再生");
            }
            for (var block : List.of(a, b, c, d)) {
                block.setType(Material.AIR, false);
                block.getRelative(0, -1, 0).setType(Material.AIR, false);
            }
            var lone = site.getRelative(10, 0, 20);
            lone.getRelative(0, -1, 0).setType(Material.STONE, false);
            lone.setType(Material.WATER, false);
            check(!net.bailanya.cebotania.flower.FluidFlowerGenerator.isRenewableSource(lone), "孤立水源不应可再生");
            lone.setType(Material.AIR, false);
            lone.getRelative(0, -1, 0).setType(Material.AIR, false);

            // 炽玫瑰：同层 3×3 岩浆源与 599～601 燃时
            CraftEngineBlocks.remove(site, false);
            var lavaFlower = DeviceChecks.place(site.getLocation(), "thermalily", FlowerController.class);
            check(lavaFlower.capacity() == 750, "炽玫瑰容量");
            var lava = site.getRelative(-1, 0, -1);
            lava.setType(Material.LAVA, false);
            var lavaGen = new net.bailanya.cebotania.flower.FluidFlowerGenerator(
                    net.bailanya.cebotania.flower.FluidFlowerGenerator.Kind.LAVA);
            lavaGen.tick(site, 0, 0, 750);
            check(lava.isEmpty() && lavaGen.burnTime() >= 599 && lavaGen.burnTime() <= 601, "炽玫瑰燃时 " + lavaGen.burnTime());
            check(lavaGen.cooldown() == 6000, "炽玫瑰冷却应为 6000");
            var lavaAbove = site.getRelative(0, 1, 0);
            lavaAbove.setType(Material.LAVA, false);
            var lavaGen2 = new net.bailanya.cebotania.flower.FluidFlowerGenerator(
                    net.bailanya.cebotania.flower.FluidFlowerGenerator.Kind.LAVA);
            lavaGen2.tick(site, 0, 0, 750);
            check(lavaAbove.getType() == Material.LAVA, "炽玫瑰使用了上一层岩浆");
            lavaAbove.setType(Material.AIR, false);
            // 存档往返
            var tag = new CompoundTag();
            lavaGen.save(tag);
            var loaded = new net.bailanya.cebotania.flower.FluidFlowerGenerator(
                    net.bailanya.cebotania.flower.FluidFlowerGenerator.Kind.LAVA);
            loaded.load(tag);
            check(loaded.burnTime() == lavaGen.burnTime() && loaded.cooldown() == lavaGen.cooldown(), "炽玫瑰存档");
            CraftEngineBlocks.remove(site, false);
        } finally {
            world.getNearbyEntities(center, 16, 6, 16).stream()
                    .filter(e -> e instanceof Item || e instanceof Sheep || e instanceof ExperienceOrb)
                    .forEach(Entity::remove);
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                var b = site.getRelative(x, 0, z);
                if (b.getType() == Material.WATER || b.getType() == Material.LAVA) b.setType(Material.AIR, false);
            }
            site.getRelative(0, 1, 0).setType(Material.AIR, false);
            CraftEngineBlocks.remove(site, false);
            site.getRelative(0, -1, 0).setType(Material.AIR, false);
        }
    }

    private static void checkTnt(FlowerController flower, Block block, int fuse, boolean consumed) {
        block.getChunk();
        var tnt = block.getWorld().spawn(block.getLocation().add(.5, .1, .5), TNTPrimed.class, e -> e.setFuseTicks(fuse));
        try {
            long before = flower.mana();
            check(tnt.isValid() && tnt.getFuseTicks() == fuse, "TNT 测试实体未就绪");
            flower.serverTick();
            check(tnt.isValid() != consumed && flower.mana() == (consumed ? 6500 : before),
                    "TNT 判定错误，位置 " + block.getX() + " 引信 " + fuse + " 原魔力 " + before);
        } finally {
            if (tnt.isValid()) tnt.remove();
        }
    }

    private static void kekimurus(org.bukkit.plugin.java.JavaPlugin plugin, Block site, Runnable next,
                                  java.util.function.Consumer<String> fail) {
        site.getChunk().setForceLoaded(true);
        var flower = place(site, "kekimurus");
        var near = site.getRelative(2, 0, 0);
        var edge = site.getRelative(-5, 0, 0);
        var outside = site.getRelative(6, 0, 0);
        var cakes = List.of(near, edge, outside);
        for (var cake : cakes) {
            cake.getRelative(0, -1, 0).setType(Material.STONE, false);
            cake.setType(Material.CAKE, false);
        }
        flower.insert(7202);
        new org.bukkit.scheduler.BukkitRunnable() {
            int age, slice, last;
            @Override public void run() {
                try {
                    check(++age < 820 && flower.capacity() == 9001, "贪食花超时或容量错误，片数 " + slice);
                    if (age <= 80) {
                        check(flower.mana() == 7202 && bites(near) == 0 && bites(edge) == 0, "不足一片仍进食");
                        if (age == 80) flower.drain(1);
                        return;
                    }
                    check(bites(outside) == 0, "吃了范围外蛋糕");
                    if (slice == 8) {
                        check(flower.mana() == 0, "无蛋糕仍产魔");
                        if (age - last < 80) return;
                        cleanup();
                        plugin.getLogger().info("CE_ACCEPT KEKIMURUS 7×1800，间隔80，最近优先、余量、5/6格、粒子通过");
                        next.run();
                        return;
                    }
                    long prior = slice == 0 ? 7201 : 0;
                    if (flower.mana() == prior) return;
                    check(flower.mana() == prior + 1800 && (slice == 0 || age - last == 80), "贪食花产量或间隔错误");
                    last = age;
                    slice++;
                    check(slice >= 7 ? near.isEmpty() : bites(near) == slice, "蛋糕切片错误 " + slice);
                    check(bites(edge) == (slice == 8 ? 1 : 0), "边界蛋糕优先级错误");
                    if (slice == 8) edge.setType(Material.AIR, false);
                    var sprites = site.getWorld().getNearbyEntitiesByType(org.bukkit.entity.TextDisplay.class,
                            site.getLocation().toCenterLocation(), 1.2);
                    check(sprites.size() == 1 && sprites.iterator().next().text().color().value() == 0x935D28, "贪食花粒子错误");
                    flower.drain(flower.mana());
                } catch (Throwable error) { cleanup(); fail.accept(error.toString()); }
            }
            private void cleanup() {
                cancel();
                for (var cake : cakes) {
                    cake.setType(Material.AIR, false);
                    cake.getRelative(0, -1, 0).setType(Material.AIR, false);
                }
                remove(site);
                site.getChunk().setForceLoaded(false);
            }
        }.runTaskTimer(plugin, 1, 1);
    }

    private static int bites(Block cake) {
        return cake.getBlockData() instanceof Cake data ? data.getBites() : -1;
    }


    private static void check(boolean ok, String detail) {
        if (!ok) throw new IllegalStateException("产魔花验收失败，" + detail);
    }
}
