package acceptance;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.bailanya.cebotania.block.FlowerController;
import net.bailanya.cebotania.block.ManaBlockController;
import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.block.RunicAltarController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.util.List;

final class ProductionChecks {
    static String run(World world) throws Exception {
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.SURVIVAL);
        var channel = Class.forName("io.netty.channel.Channel", false, BukkitServerPlayer.class.getClassLoader());
        var ce = BukkitServerPlayer.class.getConstructor(BukkitCraftEngine.class, channel)
                .newInstance(BukkitCraftEngine.instance(), null);
        ce.setPlayer(player);
        var site = new Location(world, 840, world.getMaxHeight() - 20, 830);
        world.getChunkAt(site);
        pools(site, ce);
        // 区块左下角，投料圆环同时越过 X、Z 边界。
        altar(site.clone().subtract(8, 0, 14), ce);
        thermalily(site);
        rafflowsia(site);
        return "pool=6_catalyst_results,hand,drop,insufficient,grass_seeds,7_quartz_unpacks altar=22500,head_tag,book,refund,legacy,water:5200x2,displays:5->0"
                + " thermalily=599..601x45,750,cooldown6000,reload rafflowsia=40ticks,range5,2000,1000,2100,reload";
    }

    private static void pools(Location site, BukkitServerPlayer player) {
        var pool = place(site, "mana_pool", ManaPoolController.class);
        var base = site.clone().subtract(0, 1, 0);
        for (String catalyst : List.of("none", "alchemy_catalyst", "conjuration_catalyst")) {
            boolean ordinary = catalyst.equals("none");
            boolean alchemy = catalyst.equals("alchemy_catalyst");
            if (!ordinary) check(CraftEngineBlocks.place(base, Key.of("botania", catalyst), false), "place catalyst");
            for (String input : List.of("minecraft:redstone", "minecraft:glowstone_dust")) {
                String other = input.endsWith(":redstone") ? "minecraft:glowstone_dust" : "minecraft:redstone";
                String output = ordinary ? "botania:mana_powder" : alchemy ? other : input;
                int amount = ordinary || alchemy ? 1 : 2;
                int cost = ordinary ? 500 : alchemy ? 300 : 5000;
                var inv = player.platformPlayer().getInventory();
                inv.clear();
                var stack = BotaniaItems.create(input);
                pool.setMana(cost - 1);
                BreweryChecks.click(player, site, stack);
                check(inv.getItemInMainHand().equals(stack) && pool.mana() == cost - 1, "insufficient " + catalyst);
                pool.setMana(cost);
                BreweryChecks.click(player, site, stack);
                check(inv.containsAtLeast(BotaniaItems.create(output), amount) && pool.mana() == 0, "hand " + input + catalyst);
                var center = site.clone().add(.5, .3, .5);
                pool.setMana(pool.capacity());
                var drop = site.getWorld().dropItem(center, stack);
                pool.serverTick();
                var products = site.getWorld().getNearbyEntitiesByType(Item.class, center, 2);
                check(!drop.isValid() && products.size() == 1 && pool.mana() == pool.capacity() - cost, "drop cost");
                var product = products.iterator().next();
                check(product.getItemStack().equals(BotaniaItems.create(output, amount)), "drop result");
                if (input.equals(output)) {
                    var raw = site.getWorld().dropItem(center, stack);
                    var merge = new org.bukkit.event.entity.ItemMergeEvent(product, raw);
                    merge.callEvent();
                    check(merge.isCancelled(), "newly infused output can merge back into raw input");
                    raw.remove();
                }
                product.teleport(center);
                pool.serverTick();
                check(product.isValid() && pool.mana() == pool.capacity() - cost, "infusion loop");
                product.remove();
            }
            if (alchemy) {
                for (var kind : DecorationChecks.QUARTZ) {
                    var inv = player.platformPlayer().getInventory();
                    inv.clear();
                    pool.setMana(25);
                    BreweryChecks.click(player, site, BotaniaItems.create("botania:" + kind + "_quartz"));
                    String output = "botania:quartz_" + (kind.equals("elf") ? "elven" : kind);
                    check(inv.containsAtLeast(BotaniaItems.create(output), 4) && pool.mana() == 0, "Unpack " + kind);
                }
            }
            if (!ordinary) CraftEngineBlocks.remove(base.getBlock());
        }
        player.platformPlayer().getInventory().clear();
        pool.setMana(2500);
        BreweryChecks.click(player, site, BotaniaItems.create("minecraft:short_grass"));
        check(pool.mana() == 0 && player.platformPlayer().getInventory()
                .containsAtLeast(BotaniaItems.create("botania:grass_seeds"), 1), "short grass infusion");
        CraftEngineBlocks.remove(site.getBlock());
    }

    private static void altar(Location site, BukkitServerPlayer player) {
        var altar = place(site, "runic_altar", RunicAltarController.class);
        check(altar.insert(100) == 0, "empty altar accepted mana");
        altar.syncBody();
        var body = MachineBodyChecks.body(site, "runic_altar");
        for (int round = 0; round < 2; round++) {
            int count = 0;
            for (String key : List.of("botania:manasteel_ingot", "botania:mana_powder", "minecraft:sugar_cane",
                    "minecraft:bone_meal", "minecraft:fishing_rod")) {
                check(BreweryChecks.click(player, site, BotaniaItems.create(key)), "水符文投料失败 " + key);
                check(ingredients(site).size() == ++count, "投料展示数量异常 " + count);
            }
            reload(altar);
            altar.serverTick();
            check(ingredients(site).size() == 5, "重载后投料数量异常");
            ingredients(site).getFirst().remove();
            altar.serverTick();
            var ring = ingredients(site);
            check(ring.size() == 5 && ring.stream().allMatch(d -> !d.isPersistent()
                    && (d.getLocation().getBlockX() >> 4) == (site.getBlockX() >> 4)
                    && (d.getLocation().getBlockZ() >> 4) == (site.getBlockZ() >> 4)), "投料未恢复、跨区块或被持久化");
            check(altar.insert(5200) == 5200, "水符文魔力消耗异常");
            finish(site, player);
            altar.serverTick();
            check(altar.items().isEmpty() && altar.mana() == 0 && ingredients(site).isEmpty()
                    && ring.stream().noneMatch(ItemDisplay::isValid) && body.isValid(), "水符文结算后展示异常");
            check(take(site, "botania:rune_water").getAmount() == 2
                    && site.getWorld().getNearbyEntitiesByType(Item.class, site, 3).isEmpty(), "水符文掉落异常");
        }
        var sourceSite = site.clone().add(2, 0, 0);
        var source = place(sourceSite, "mana_pool", ManaPoolController.class);
        source.installSpark();
        var tag = ItemStack.of(Material.NAME_TAG);
        tag.editMeta(m -> m.customName(Component.text("CeAltar")));
        var book = ItemStack.of(Material.WRITTEN_BOOK);
        book.editMeta(BookMeta.class, b -> {
            b.setAuthor("Test");
            b.setTitle("CeBook");
            b.addPages(Component.text("notes"), Component.text("a".repeat(64)));
        });
        for (var identity : List.of(tag, book)) {
            for (String key : List.of("minecraft:skeleton_skull", "botania:pixie_dust", "minecraft:prismarine_crystals", "minecraft:golden_apple")) {
                check(BreweryChecks.click(player, site, BotaniaItems.create(key)), "altar input " + key);
            }
            check(altar.capacity() == 0 && altar.insert(22500) == 0, "missing head identity");
            check(altar.addItem(ItemStack.of(Material.NAME_TAG)) && altar.capacity() == 0, "unnamed tag");
            altar.popItem();
            check(BreweryChecks.click(player, site, identity) && altar.capacity() == 22500, "head accepted");
            check(altar.insert(21000) == 21000, "old mana cap");
            reload(altar);
            check(altar.mana() == 21000, "head reload");
            source.setMana(2000);
            for (int i = 0; i < 5; i++) source.serverTick();
            check(altar.mana() == 22500 && source.mana() == 500 && altar.room() == 0 && altar.insert(1) == 0,
                    "head spark debit or overcharge");
            finish(site, player);
            var head = take(site, "minecraft:player_head");
            var profile = head.getData(DataComponentTypes.PROFILE);
            check(profile != null && (identity == tag ? "CeAltar".equals(profile.name())
                    : "CeBook".equals(profile.name()) && !profile.properties().isEmpty()), "head profile " + profile);
        }

        for (var mode : List.of(GameMode.SURVIVAL, GameMode.CREATIVE)) {
            player.platformPlayer().setGameMode(mode);
            var rune = BotaniaItems.create("botania:rune_earth");
            rune.editMeta(m -> m.customName(Component.text("Return me")));
            for (var stack : List.of(rune, BotaniaItems.create("botania:rune_winter"), BotaniaItems.create("botania:mana_diamond"),
                    BotaniaItems.create("botania:mana_diamond"))) BreweryChecks.click(player, site, stack);
            reload(altar);
            check(altar.insert(20000) == 12000, "wrath capacity");
            finish(site, player);
            take(site, "botania:rune_wrath");
            if (mode == GameMode.SURVIVAL) {
                check(take(site, "botania:rune_earth").equals(rune), "returned metadata");
                take(site, "botania:rune_winter");
            }
            check(site.getWorld().getNearbyEntitiesByType(Item.class, site, 3).isEmpty(), "extra rune output");
        }
        player.platformPlayer().setGameMode(GameMode.SURVIVAL);
        var old = new CompoundTag();
        var data = new CompoundTag();
        data.putString("items", "botania:mana_diamond,botania:mana_diamond,botania:rune_winter,botania:rune_earth");
        data.putLong("mana", 5001);
        old.put("cebotania:runic_altar", data);
        altar.loadCustomData(old);
        check(altar.mana() == 5001 && altar.capacity() == 12000 && altar.items().size() == 4, "legacy altar");
        data.putString("items", "minecraft:skeleton_skull,botania:pixie_dust,minecraft:prismarine_crystals,minecraft:golden_apple");
        data.putLong("mana", 20000);
        altar.loadCustomData(old);
        check(altar.room() == 0 && altar.addItem(tag) && altar.mana() == 20000 && altar.room() == 2500,
                "legacy head lost its charge");
        // CE 家具在拆除后可能已释放底层实体引用，提前保留 Bukkit 实体进行断言。
        var base = body.baseEntity();
        CraftEngineBlocks.remove(sourceSite.getBlock());
        CraftEngineBlocks.remove(site.getBlock());
        check(ingredients(site).isEmpty() && !base.isValid(), "拆除后仍有投料或本体");
    }

    // 检查整个投料高度范围，不依赖物品材质或插件标记，未标记的残留也会导致失败。
    private static List<ItemDisplay> ingredients(Location site) {
        return site.getWorld().getNearbyEntitiesByType(ItemDisplay.class, site.clone().add(.5, 1.15, .5), .8)
                .stream().filter(d -> Math.abs(d.getY() - site.getY() - 1.15) < .01).toList();
    }

    private static void finish(Location site, BukkitServerPlayer player) {
        BreweryChecks.click(player, site, BotaniaItems.create("botania:livingrock"));
        BreweryChecks.click(player, site, BotaniaItems.create(BotaniaItems.WAND));
        check(ingredients(site).isEmpty(), "合成后仍有悬浮投料");
    }

    private static ItemStack take(Location site, String id) {
        var drop = site.getWorld().getNearbyEntitiesByType(Item.class, site, 3).stream()
                .filter(i -> BotaniaItems.isAny(i.getItemStack(), id)).findFirst().orElseThrow(() -> new IllegalStateException("missing " + id));
        var result = drop.getItemStack().clone();
        drop.remove();
        return result;
    }

    private static void thermalily(Location site) {
        var lily = flower(site, "thermalily");
        var lava = site.clone().add(1, 0, 1).getBlock();
        lava.setBlockData(org.bukkit.Bukkit.createBlockData("minecraft:lava[level=1]"), false);
        lily.serverTick();
        check(lily.mana() == 0 && lava.getType() == Material.LAVA, "流动岩浆不应被消耗");
        lava.setType(Material.LAVA, false);
        lily.serverTick();
        check(lava.isEmpty() && lily.capacity() == 750 && lily.mana() == 0, "岩浆源消耗或容量");
        // 燃烧刻数 599～601，每刻 45 魔力。
        long generated = 0; int burning = 0;
        for (int i = 0; i < 610; i++) {
            if (i == 244) reload(lily);
            lily.serverTick();
            long now = lily.extract(750);
            if (now > 0) { generated += now; burning++; }
            else if (i > 10) break;
        }
        check(burning >= 599 && burning <= 601 && generated == burning * 45L, "燃烧刻数或魔力 " + burning + "/" + generated);
        // 满魔时不消耗岩浆源。
        lily.insert(750);
        lava.setType(Material.LAVA, false);
        lily.serverTick();
        check(lava.getType() == Material.LAVA && lily.mana() == 750, "满魔错误消耗岩浆源");
        lily.drain(750);
        // 冷却中投入岩浆：被消耗并重置冷却，但不重新燃烧。
        lily.serverTick();
        check(lava.isEmpty() && lily.mana() == 0, "冷却中投入岩浆未消耗或提前燃烧");
        ticks(lily, 6000);
        lava.setType(Material.LAVA, false);
        lily.serverTick();
        check(lava.isEmpty() && lily.mana() == 0, "冷却结束后未重新开始燃烧");
        lily.serverTick();
        check(lily.mana() == 45, "重新燃烧首刻产量 " + lily.mana());
        CraftEngineBlocks.remove(site.getBlock());
    }

    private static void rafflowsia(Location site) {
        var raff = flower(site, "rafflowsia");
        var edge = site.clone().add(5, 0, 5);
        var outside = site.clone().add(-6, 0, 0);
        flower(outside, "endoflame");
        flower(site.clone().add(-1, 0, 0), "rafflowsia");
        flower(edge, "endoflame");
        ticks(raff, 39);
        check(raff.mana() == 0 && CraftEngineBlocks.isCustomBlock(edge.getBlock()), "early meal");
        raff.serverTick();
        check(raff.mana() == 2000 && edge.getBlock().isEmpty() && CraftEngineBlocks.isCustomBlock(outside.getBlock()), "first meal/range");
        reload(raff);
        flower(edge, "endoflame");
        ticks(raff, 40);
        check(raff.mana() == 3000, "second identical meal");
        flower(edge, "thermalily");
        ticks(raff, 40);
        check(raff.mana() == 5100 && raff.capacity() == 638554, "new species");
        flower(edge, "endoflame");
        raff.insert(raff.room() - 2099);
        ticks(raff, 40);
        check(CraftEngineBlocks.isCustomBlock(edge.getBlock()), "ate with less than 2100 room");
        raff.extract(1);
        ticks(raff, 40);
        check(edge.getBlock().isEmpty() && raff.room() == 0, "skipped exact meal threshold");
        for (var l : List.of(site, outside, site.clone().add(-1,0,0))) CraftEngineBlocks.remove(l.getBlock());
    }

    static void rosaArcana(org.bukkit.entity.Player player, Location site) throws ReflectiveOperationException {
        var rose = flower(site, "rosa_arcana");
        var center = site.clone().add(.5, 0, .5);
        check(rose.capacity() == 6000, "蔷薇容量");
        player.setExperienceLevelAndProgress(1);
        player.teleport(center.clone().add(2, 0, 0));
        rose.serverTick();
        check(player.calculateTotalExperiencePoints() == 1, "范围外扣经验");
        player.teleport(center.clone().add(1, 0, 0));
        EcologyChecks.botMode(player, GameMode.SPECTATOR);
        rose.serverTick();
        check(player.calculateTotalExperiencePoints() == 1, "旁观者扣经验");
        EcologyChecks.botMode(player, GameMode.SURVIVAL);
        var orb = site.getWorld().spawn(center, org.bukkit.entity.ExperienceOrb.class, xp -> {
            xp.setExperience(3);
            xp.setCount(2);
        });
        rose.serverTick();
        check(rose.mana() == 150 && orb.getCount() == 1 && player.calculateTotalExperiencePoints() == 1, "经验球优先");
        rose.serverTick();
        check(rose.mana() == 300 && !orb.isValid(), "合并经验球按份吸收");
        rose.serverTick();
        check(player.calculateTotalExperiencePoints() == 0 && player.getExpCooldown() >= 10 && rose.mana() == 300, "抽取最后一点经验");
        rose.serverTick();
        rose.serverTick();
        check(rose.mana() == 350, "玩家经验转魔");
        player.setLevel(2);
        player.setTotalExperience(0);
        int before = player.calculateTotalExperiencePoints();
        rose.serverTick();
        int used = before - player.calculateTotalExperiencePoints();
        rose.serverTick();
        check((used == 1 || used == 3) && rose.mana() == 350 + used * 50, "等级经验抽取");
        rose.insert(6000);
        rose.serverTick();
        check(player.calculateTotalExperiencePoints() == before - used, "满魔仍抽经验");
        CraftEngineBlocks.remove(site.getBlock(), false);
        site.clone().subtract(0, 1, 0).getBlock().setType(Material.AIR, false);
        org.bukkit.Bukkit.getLogger().info("CE_ACCEPT ROSA_ARCANA 玩家、范围、旁观、经验球优先、合并、满魔通过");
    }

    private static FlowerController flower(Location site, String id) {
        site.clone().subtract(0, 1, 0).getBlock().setType(Material.DIRT, false);
        return place(site, id, FlowerController.class);
    }

    private static <T extends ManaBlockController> T place(Location site, String id, Class<T> type) {
        check(CraftEngineBlocks.place(site, Key.of("botania", id), false), "place " + id);
        var storage = BukkitAdaptor.adapt(site.getWorld()).storageWorld();
        var pos = new BlockPos(site.getBlockX(), site.getBlockY(), site.getBlockZ());
        return storage.getBlockEntityAtIfLoaded(pos).controller.get(type, 0);
    }

    private static void reload(ManaBlockController controller) {
        var tag = new CompoundTag();
        controller.saveCustomData(tag);
        controller.loadCustomData(tag);
    }

    private static void ticks(ManaBlockController controller, int count) {
        for (int i = 0; i < count; i++) controller.serverTick();
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("production: " + message);
    }
}
