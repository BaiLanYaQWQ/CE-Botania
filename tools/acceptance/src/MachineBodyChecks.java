package acceptance;

import net.bailanya.cebotania.block.HourglassController;
import net.bailanya.cebotania.block.MachineController;
import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.block.RunicAltarController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent;
import net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.List;

final class MachineBodyChecks {
    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("Machine body: " + message);
    }

    private static List<BukkitFurniture> bodies(Location site) {
        return site.getWorld().getNearbyEntities(site.clone().toCenterLocation(), .45, .8, .45).stream()
                .filter(CraftEngineFurniture::isFurniture).map(CraftEngineFurniture::getLoadedFurnitureByMetaEntity)
                .filter(f -> f != null && f.id().equals(Key.of("botania:machine_body"))).toList();
    }

    static BukkitFurniture body(Location site, String variant) {
        var all = bodies(site);
        check(all.size() == 1, variant + " count=" + all.size());
        var f = all.getFirst();
        check(!f.baseEntity().isPersistent() && variant.equals(f.currentVariant().name()), "variant " + f.currentVariant().name());
        boolean visual = variant.contains("_pool") || variant.equals("runic_altar");
        check(f.elements().size() == (visual ? 1 : 0), variant + " elements");
        return f;
    }

    static void use(Player p, BukkitFurniture f, ItemStack held) {
        p.getInventory().setItemInMainHand(held);
        var event = new FurnitureInteractEvent(p, f, InteractionHand.MAIN_HAND,
                f.location().clone().add(0, .375, 0), f.hitboxes().getFirst());
        event.callEvent();
        check(event.isCancelled(), "unhandled click");
    }

    static void device(org.bukkit.block.Block block, String id, Direction facing) {
        boolean alongX = facing == Direction.EAST || facing == Direction.WEST;
        BoundingBox expected = switch (id) {
            case "botania:drum_wild", "botania:drum_canopy", "botania:drum_gathering" ->
                    new BoundingBox(3/16d, 1/16d, 3/16d, 13/16d, 15/16d, 13/16d);
            case "botania:forest_eye" -> new BoundingBox(.25, .25, .25, .75, .75, .75);
            case "botania:spawner_claw" -> new BoundingBox(.125, 0, .125, .875, .125, .875);
            case "botania:hourglass" -> new BoundingBox(.25, 0, .25, .75, 1.15, .75);
            case "botania:animated_torch" -> new BoundingBox(0, 0, 0, 1, .375, 1);
            case "botania:avatar" -> alongX
                    ? new BoundingBox(5/16d, 0, 3.5/16, 11/16d, 17/16d, 12.5/16)
                    : new BoundingBox(3.5/16, 0, 5/16d, 12.5/16, 17/16d, 11/16d);
            default -> throw new IllegalStateException(id);
        };
        var boxes = block.getCollisionShape().getBoundingBoxes();
        check(boxes.size() == 1 && boxes.contains(expected), id + " collision " + boxes);
        var storage = BukkitAdaptor.adapt(block.getWorld()).storageWorld();
        var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        storage.getBlockEntityAtIfLoaded(pos, false).controller.get(MachineController.class, 0).syncBody();
        String variant = id.equals("botania:avatar") ? (alongX ? "avatar_x" : "avatar_z") : Key.of(id).value();
        sweep(block.getLocation(), body(block.getLocation(), variant));
    }

    // Compare the actual CE collider positions, not the YAML. Sweep both standing and crawling players.
    private static void sweep(Location site, BukkitFurniture f) {
        var client = new ArrayList<BoundingBox>();
        var server = site.getBlock().getCollisionShape().getBoundingBoxes();
        for (var hit : f.hitboxes()) {
            check(hit.partCount() == 2 && hit.part(1).interactive(), "inactive part " + hit.partCount() + " " + hit.part(0));
            var box = hit.part(0).aabb();
            client.add(new BoundingBox(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)
                    .shift(-site.x(), -site.y(), -site.z()));
        }
        for (int x = -4; x <= 20; x++) for (int z = -4; z <= 20; z++) {
            for (int y = 0; y <= 19; y++) for (double h : new double[]{.6, 1.8}) {
                var player = new BoundingBox(x/16d - .3, y/16d, z/16d - .3, x/16d + .3, y/16d + h, z/16d + .3);
                boolean actual = client.stream().anyMatch(player::overlaps);
                boolean expected = server.stream().anyMatch(player::overlaps);
                if (actual != expected) throw new IllegalStateException(f.currentVariant().name() + " x,y,z,h=" + x + "," + y + "," + z
                        + "," + h + " server=" + server + " client=" + client);
            }
        }
    }

    static void verifyUpgrade(JavaPlugin plugin, Location at) {
        var storage = BukkitAdaptor.adapt(at.getWorld()).storageWorld();
        var pos = new BlockPos(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        var pool = storage.getBlockEntityAtIfLoaded(pos.offset(10, 9, 11), false).controller.get(ManaPoolController.class, 0);
        check(pool.mana() == 23456 && pool.isOutputting() && pool.hasSpark(), "old pool data " + pool.mana());
        var altar = storage.getBlockEntityAtIfLoaded(pos.offset(13, 0, 11), false).controller.get(RunicAltarController.class, 0);
        check(altar.mana() == 5001 && altar.items().size() == 4 && altar.capacity() == 12000, "old altar");
        body(at.clone().add(10, 9, 11), "mana_pool_full");
        body(at.clone().add(13, 0, 11), "runic_altar");
        body(at, "hourglass");
        body(at.clone().add(2, 0, 0), "avatar_z");
        body(at.clone().add(4, 0, 0), "animated_torch");
        plugin.getLogger().info("CE_ACCEPT MACHINE_SAVE pool=23456,output,spark altar=5001,4 machines=5 one_body_each=true");
    }

    static void run(JavaPlugin plugin, World world, Runnable next, java.util.function.Consumer<String> fail) throws Exception {
        var ce = BreweryChecks.createPlayer(world);
        var player = ce.platformPlayer();
        var site = new Location(world, 810, world.getMaxHeight() - 38, 810);
        world.getChunkAt(site);
        var handle = player.getClass().getMethod("getHandle").invoke(player);
        handle.getClass().getMethod("setOnGround", boolean.class).invoke(handle, true);
        for (var id : List.of("mana_pool", "diluted_pool", "fabulous_pool", "creative_pool", "runic_altar",
                "apothecary_default", "mana_spreader", "elven_spreader", "gaia_spreader", "redstone_spreader")) {
            check(CraftEngineBlocks.place(site, Key.of("botania", id), false), "放置 " + id);
            var block = site.getBlock();
            var state = CraftEngineBlocks.getCustomBlockState(block);
            var settings = state.settings();
            boolean wood = id.endsWith("_spreader");
            float hardness = id.equals("apothecary_default") ? 3.5f : 2f;
            check(settings.hardness() == hardness && settings.resistance() == (wood || hardness == 3.5f ? hardness : 10f)
                    && settings.requireCorrectTool() == !wood, "方块强度 " + id);
            var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
            var raw = state.customBlockState().minecraftState();
            player.getInventory().clear();
            float byHand = ce.getDestroyProgress(raw, pos);
            player.getInventory().setItemInMainHand(BotaniaItems.create(wood ? "botania:manasteel_axe" : "botania:manasteel_pick"));
            float progress = ce.getDestroyProgress(raw, pos);
            check(Math.abs(progress - 6.2f / hardness / 30) < .00001 && Math.abs(byHand - 1f / hardness / (wood ? 30 : 100)) < .00001,
                    id + " 采掘进度 " + byHand + "/" + progress + " 错误工具倍率 " + settings.incorrectToolSpeed());
            player.getInventory().clear();
            check(player.breakBlock(block) && DeviceChecks.dropCount(site, "botania:" + id) == (wood ? 1 : 0), "空手掉落 " + id);
            world.getNearbyEntitiesByType(Item.class, site, 3).forEach(Item::remove);
        }
        record Strength(String id, float hardness, float resistance, boolean requiresPick) {}
        for (var expected : List.of(new Strength("tiny_planet_block", 20, 100, true),
                new Strength("pump", 2, 10, true), new Strength("spark_changer", 2, 10, true),
                new Strength("prism", .3f, .3f, false), new Strength("mana_flame", 0, 0, false),
                new Strength("enchanter", 3, 5, false))) {
            for (var state : CraftEngineBlocks.byId(Key.of("botania", expected.id())).variantProvider().states()) {
                var settings = state.settings();
                check(settings.hardness() == expected.hardness() && settings.resistance() == expected.resistance()
                        && settings.requireCorrectTool() == expected.requiresPick(), "设备强度 " + expected.id());
            }
        }
        plugin.getLogger().info("CE_ACCEPT MINING 10 种方块徒手与魔力钢工具采掘进度、徒手掉落及 6 种设备强度通过");
        for (var id : List.of("mana_pool", "diluted_pool", "fabulous_pool", "creative_pool", "runic_altar",
                "hourglass", "animated_torch", "avatar", "brewery", "drum_wild", "drum_canopy", "drum_gathering",
                "forest_eye", "spawner_claw")) {
            var machine = DeviceChecks.place(site, id, MachineController.class);
            machine.syncBody();
            machine.syncBody();
            boolean creative = id.equals("creative_pool");
            var f = body(site, creative ? id + "_full" : id.equals("avatar") ? "avatar_z" : id);
            sweep(site, f);
            if (id.equals("runic_altar")) {
                var boxes = site.getBlock().getCollisionShape().getBoundingBoxes();
                // The server can join the two tiers and partition their union into overlapping boxes.
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y < 16; y++) {
                    var point = new org.bukkit.util.Vector((x + .5)/16, (y + .5)/16, (z + .5)/16);
                    boolean inside = y < 12 && (y >= 6 || x >= 2 && x < 14 && z >= 2 && z < 14);
                    if (boxes.stream().anyMatch(box -> box.contains(point)) != inside) {
                        throw new IllegalStateException("altar shape at " + point + " " + boxes);
                    }
                }
            }
            if (machine instanceof ManaPoolController pool) {
                pool.setMana(500);
                pool.syncBody();
                check(f == body(site, id + "_full"), "replaced pool");
                use(player, f, new ItemStack(Material.REDSTONE));
                check(player.getInventory().containsAtLeast(BotaniaItems.create("botania:mana_powder"), 1)
                        && pool.mana() == (creative ? 1000000 : 0), id + " infusion " + pool.mana());
                pool.syncBody();
                check(f == body(site, creative ? id + "_full" : id), "drained variant");
                player.setSneaking(true);
                use(player, f, BotaniaItems.create(BotaniaItems.WAND));
                check(pool.isOutputting(), "wand direction");
                player.setSneaking(false);
                use(player, f, BotaniaItems.create("botania:spark"));
                check(pool.hasSpark() && player.getInventory().getItemInMainHand().isEmpty(), "spark install");
            } else if (machine instanceof RunicAltarController altar) {
                for (var name : List.of("rune_earth", "rune_winter", "mana_diamond", "mana_diamond")) {
                    use(player, f, BotaniaItems.create("botania:" + name));
                }
                check(altar.items().size() == 4 && altar.insert(20000) == 12000, "altar feed " + altar.items());
                use(player, f, BotaniaItems.create("botania:livingrock"));
                use(player, f, BotaniaItems.create(BotaniaItems.WAND));
                check(altar.items().isEmpty() && DeviceChecks.dropCount(site, "botania:rune_wrath") == 1, "rune crafting");
                for (var name : List.of("rune_earth", "rune_winter", "mana_diamond", "mana_diamond")) {
                    use(player, f, BotaniaItems.create("botania:" + name));
                }
                check(altar.insert(12000) == 12000, "second altar recipe");
                use(player, f, BotaniaItems.create("botania:livingrock"));
                check(altar.hasLivingrock(), "unfinished altar cap");
            } else if (machine instanceof HourglassController timer) {
                use(player, f, new ItemStack(Material.SAND));
                check(timer.total() == 20, "timer input");
            }
            player.getInventory().clear();
            var event = new FurnitureBreakEvent(player, f);
            event.callEvent();
            check(event.isCancelled() && !site.getBlock().isEmpty(), "生存点击碰撞体绕过采掘 " + id);
            player.getInventory().setItemInMainHand(BotaniaItems.create("botania:manasteel_pick"));
            check(player.breakBlock(site.getBlock()) && site.getBlock().isEmpty() && DeviceChecks.dropCount(site, "botania:" + id) == 1,
                    "break " + id + " drops=" + DeviceChecks.dropCount(site, "botania:" + id));
            if (machine instanceof RunicAltarController) {
                check(DeviceChecks.dropCount(site, "botania:mana_diamond") == 2
                        && DeviceChecks.dropCount(site, "botania:livingrock") == 1, "lost or duplicated ingredient");
            }
            if (machine instanceof ManaPoolController) {
                check(DeviceChecks.dropCount(site, "botania:spark") == 1, "lost or duplicated spark");
            }
            check(!f.isValid() && bodies(site).isEmpty(), "orphan " + id);
            world.getNearbyEntitiesByType(Item.class, site, 3).forEach(Item::remove);
        }
        plugin.getLogger().info("CE_ACCEPT MACHINE_BODY types=14 sweep=standing,crawling pools=empty,full,infuse,sneak_wand,spark altar=wrath:12000 break=one cleanup=ok");
        gravity(plugin, site, next, fail);
    }

    private static void gravity(JavaPlugin plugin, Location base, Runnable next, java.util.function.Consumer<String> fail)
            throws ReflectiveOperationException {
        record Landing(Item item, double height) {}
        var checks = new ArrayList<Landing>();
        var sites = new ArrayList<Location>();
        var world = base.getWorld();
        for (var id : List.of("hourglass", "avatar", "animated_torch", "brewery", "runic_altar",
                "mana_pool", "fabulous_pool", "diluted_pool", "creative_pool", "drum_wild", "drum_canopy",
                "drum_gathering", "forest_eye", "spawner_claw")) {
            var pos = base.clone().add(3 * sites.size(), 0, 0);
            sites.add(pos);
            pos.getChunk().setForceLoaded(true);
            DeviceChecks.place(pos, id, MachineController.class);
            double top = switch (id) {
                case "hourglass" -> 1.15;
                case "avatar" -> 17/16d;
                case "animated_torch", "diluted_pool" -> .375;
                case "brewery" -> .95;
                case "runic_altar", "forest_eye" -> .75;
                case "drum_wild", "drum_canopy", "drum_gathering" -> 15/16d;
                case "spawner_claw" -> .125;
                case "creative_pool" -> .625;
                default -> .5;
            };
            boolean pool = id.endsWith("_pool");
            var drop = world.dropItem(pos.clone().add(.5, 2.5, .5), new ItemStack(Material.STONE_BUTTON));
            drop.setVelocity(new org.bukkit.util.Vector());
            drop.setPickupDelay(200);
            checks.add(new Landing(drop, pool ? (id.equals("diluted_pool") ? .0625 : .125) : top));
            if (pool) {
                var edge = world.dropItem(pos.clone().add(.05, 2.5, .5), new ItemStack(Material.OAK_BUTTON));
                edge.setVelocity(new org.bukkit.util.Vector());
                edge.setPickupDelay(200);
                checks.add(new Landing(edge, top));
            }
        }
        var creatorType = Class.forName("org.leavesmc.leaves.entity.bot.BotCreator");
        var factory = creatorType.getMethod("of", String.class, Location.class)
                .invoke(null, "CeBodyCheck", base.clone().add(.5, 3, .5));
        var bot = (Player) creatorType.getMethod("spawn").invoke(factory);
        check(bot != null, "missing test player");
        bot.setGameMode(org.bukkit.GameMode.SURVIVAL);
        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                check(Math.abs(bot.getY() - base.y() - 1.15) < .001, "hourglass feet y=" + bot.getY());
                for (var expected : checks) {
                    double y = expected.item().getY() - base.y();
                    check(expected.item().isValid() && Math.abs(y - expected.height()) < .001,
                            "landing at " + expected.item().getX() + " expected " + expected.height() + " got " + y);
                }
                ProductionChecks.rosaArcana(bot, base.clone().add(0, 6, 0));
                Class.forName("org.leavesmc.leaves.entity.bot.Bot").getMethod("remove", boolean.class).invoke(bot, false);
                checks.forEach(c -> c.item().remove());
                for (var site : sites) {
                    check(bodies(site).size() == 1, "missing scheduled body " + site);
                    CraftEngineBlocks.remove(site.getBlock(), false);
                    check(bodies(site).isEmpty(), "orphan after block removal " + site);
                    site.getChunk().setForceLoaded(false);
                }
                plugin.getLogger().info("CE_ACCEPT MACHINE_GRAVITY player=hourglass:1.15 items=18 pool_floors=4 rims=4 removed=14");
                next.run();
            } catch (Throwable failure) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "Machine gravity", failure);
                fail.accept(failure.toString());
            }
        }, 30L);
    }
}
