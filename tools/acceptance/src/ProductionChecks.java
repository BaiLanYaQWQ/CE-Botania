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
        altar(site, ce);
        thermalily(site);
        rafflowsia(site);
        return "pool=6_catalyst_results,hand,drop,insufficient,grass_seeds,7_quartz_unpacks altar=22500,head_tag,book,refund,legacy"
                + " thermalily=600x45,750,weighted_cooldown,reload rafflowsia=40ticks,range5,2000,1000,2100,reload";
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
        CraftEngineBlocks.remove(sourceSite.getBlock());
        CraftEngineBlocks.remove(site.getBlock());
    }

    private static void finish(Location site, BukkitServerPlayer player) {
        BreweryChecks.click(player, site, BotaniaItems.create("botania:livingrock"));
        BreweryChecks.click(player, site, BotaniaItems.create(BotaniaItems.WAND));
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
        check(lily.mana() == 0 && lava.getType() == Material.LAVA, "flowing lava consumed");
        lava.setType(Material.LAVA, false);
        lava.setBlockData(Material.LAVA.createBlockData(), false);
        lily.serverTick();
        check(lava.isEmpty() && lily.comparatorSignal() == 0 && lily.capacity() == 750, "lava source or comparator");
        long generated = 0;
        for (int i = 0; i < 600; i++) {
            if (i == 244) reload(lily);
            lily.serverTick();
            generated += lily.extract(100);
        }
        int strength = lily.comparatorSignal();
        check(generated == 27000 && strength >= 1 && strength <= 15, "600 burning ticks");
        ticks(lily, 100);
        lava.setType(Material.LAVA, false);
        lily.serverTick();
        check(lava.isEmpty() && lily.mana() == 0 && lily.comparatorSignal() == strength, "early lava");
        reload(lily);
        ticks(lily, 400 * strength - 1);
        lava.setType(Material.LAVA, false);
        lily.serverTick();
        ticks(lily, 25);
        check(lily.mana() == 750 && lily.comparatorSignal() == 0, "cooldown expiry or buffer clamp");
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
