package acceptance;

import net.bailanya.cebotania.block.SpreaderController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Location;
import org.bukkit.util.BoundingBox;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.block.FlowerController;
import net.bailanya.cebotania.core.BotaniaRuntime;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.bailanya.cebotania.block.LegacyFurniture;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.world.BlockHitResult;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
import static acceptance.DeviceChecks.*;

import java.util.List;

final class SpreaderChecks {

    private SpreaderChecks() {}

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("Spreader: " + message);
    }

    private record Placement(Direction face, float yaw, float pitch, Vector aim, boolean sneak) {
        Placement(Direction face, float yaw, float pitch, int x, int y, int z) {
            this(face, yaw, pitch, new Vector(x, y, z).normalize(), false);
        }

        static Placement precise(Direction face, float yaw, float pitch) {
            return new Placement(face, yaw, pitch,
                    new Location(null, 0, 0, 0, yaw, pitch).getDirection().multiply(-1), true);
        }
    }

    static void placement(JavaPlugin plugin, BukkitServerPlayer ce, Location site) {
        var player = ce.platformPlayer();
        var world = site.getWorld();
        var center = site.clone().toCenterLocation();
        var cases = List.of(
                new Placement(Direction.UP, -90, 70, -1, 0, 0),
                new Placement(Direction.DOWN, 90, -74.9f, 1, 0, 0),
                new Placement(Direction.EAST, 180, 57, 0, 0, 1),
                new Placement(Direction.WEST, 0, 17, 0, 0, -1),
                new Placement(Direction.SOUTH, 32, -24, 1, 0, -1),
                Placement.precise(Direction.NORTH, 32, -24),
                new Placement(Direction.UP, 180, 74.9f, 0, 0, 1),
                new Placement(Direction.UP, -90, 75, 0, 1, 0),
                new Placement(Direction.DOWN, 90, -75, 0, -1, 0),
                new Placement(Direction.UP, 32, 90, 0, 1, 0),
                new Placement(Direction.DOWN, -137, -90, 0, -1, 0),
                Placement.precise(Direction.UP, -90, 80));
        int count = 0;
        for (String name : List.of("mana_spreader", "elven_spreader", "gaia_spreader", "redstone_spreader")) {
            for (var sample : cases) {
                var face = sample.face();
                String id = "botania:" + name;
                var block = site.getBlock();
                var support = block.getRelative(-face.stepX(), -face.stepY(), -face.stepZ());
                support.setType(Material.STONE);
                player.setSneaking(sample.sneak());
                player.setRotation(sample.yaw(), sample.pitch());
                player.getInventory().setItemInMainHand(BotaniaItems.create(id));
                var hit = new BlockHitResult(new Vec3d(center.x() - .5 * face.stepX(), center.y() - .5 * face.stepY(),
                        center.z() - .5 * face.stepZ()), face, new BlockPos(support.getX(), support.getY(), support.getZ()), false);
                var use = new UseOnContext(BukkitAdaptor.adapt(world), ce, InteractionHand.MAIN_HAND,
                        BukkitAdaptor.adapt(player.getInventory().getItemInMainHand()), hit);
                var result = CraftEngineItems.byId(id).behavior().useOnBlock(use);
                check(result.success() && player.getInventory().getItemInMainHand().isEmpty(), "place " + id + " " + face + " " + result);
                var device = placedSpreader(site);
                check(device != null && CraftEngineBlocks.isCustomBlock(block), "未放置发射器方块 " + id + face);
                checkShape(site);
                var expected = sample.aim();
                check(device.aim().distance(expected) < .0001, "placement " + sample + " " + device.aim());
                player.setSneaking(false);
                support.setType(Material.AIR);
                check(CraftEngineBlocks.isCustomBlock(block) && placedSpreader(site) == device, "removed with support " + face);
                if (Math.abs(expected.getY()) == 1) {
                    check(device.facingName().equals(expected.getY() > 0 ? "上" : "下"), "vertical label " + sample);
                    var saved = new CompoundTag();
                    device.saveCustomData(saved);
                    device.rotate();
                    device.loadCustomData(saved);
                    check(device.aim().distance(expected) < .0001, "vertical reload " + sample);
                    shootPlaced(site, device, expected);
                } else if (expected.getX() == -1) {
                    shootPlaced(site, device, expected);
                    aimAndShoot(player, site, device);
                }
                check(player.breakBlock(block), "生存拆除 " + id);
                var items = world.getNearbyEntitiesByType(Item.class, center, 1.3);
                check(items.size() == 1 && items.iterator().next().getItemStack().getAmount() == 1
                        && BotaniaItems.isAny(items.iterator().next().getItemStack(), id), "drop " + id + " " + items);
                items.iterator().next().remove();
                check(placedSpreader(site) == null && world.getNearbyEntitiesByType(ItemDisplay.class, center, 1.3).isEmpty(),
                        "orphan " + id);
                count++;
            }
        }
        flowerSupply(site);
        plugin.getLogger().info("CE_ACCEPT SPREADER_BLOCK placements=" + count
                + " east_down=west vertical=up,down boundary=74.9/75/90 sneak=oblique supports=removed drops=1 wand=up,down redstone=edges,held,low,inflight,rearm9 wisp=165,96,48 cleanup=immediate"
                + " flowers=6/7,cross_chunk,bound relay=160");
    }

    private static void flowerSupply(Location site) {
        var source = spreader(site, "mana_spreader");
        var far = site.clone().add(-7, 0, 0);
        var edge = site.clone().add(-6, 0, 0);
        var near = site.clone().add(-2, 0, 0);
        for (var at : List.of(far, edge, near)) at.getBlock().getRelative(0, -1, 0).setType(Material.DIRT);
        var outside = place(far, "endoflame", FlowerController.class);
        var boundary = place(edge, "endoflame", FlowerController.class);
        var inside = place(near, "endoflame", FlowerController.class);
        check(site.getChunk() != edge.getChunk(), "boundary fixture not across a chunk");
        outside.insert(200);
        boundary.insert(175);
        inside.insert(200);
        // 首次刻自动绑定 6 格内最近的魔力发射器并推出已有魔力；7 格花不绑定。
        outside.serverTick();
        boundary.serverTick();
        inside.serverTick();
        check(source.mana() == 375 && boundary.mana() == 0 && inside.mana() == 0 && outside.mana() == 200,
                "flower auto bind/push " + source.mana() + "/" + boundary.mana() + "/" + inside.mana()
                        + "/" + outside.mana());
        // 6 格欧氏距离内可手动重绑，超距和非法目标拒绝。
        var secondLoc = site.clone().add(-3, 0, 2);
        var second = spreader(secondLoc, "mana_spreader");
        var secondPos = new BlockPos(secondLoc.getBlockX(), secondLoc.getBlockY(), secondLoc.getBlockZ());
        check(inside.bindCollector(secondPos), "manual rebind failed");
        inside.insert(120);
        inside.serverTick();
        check(boundary.bindCollector(secondPos), "boundary rebind failed");
        boundary.insert(45);
        boundary.serverTick();
        check(second.mana() == 165 && source.mana() == 375,
                "rebind transfer " + second.mana() + "/" + source.mana());
        check(!inside.bindCollector(new BlockPos(site.getBlockX(), site.getBlockY() + 5, site.getBlockZ())),
                "non-spreader target accepted");
        var thirdLoc = site.clone().add(10, 0, 0);
        spreader(thirdLoc, "mana_spreader");
        check(!outside.bindCollector(new BlockPos(thirdLoc.getBlockX(), thirdLoc.getBlockY(), thirdLoc.getBlockZ())),
                "out-of-range binding accepted");
        check(outside.boundCollector() == null && outside.mana() == 200 && source.mana() == 375,
                "far flower state changed");
        removeSpreader(thirdLoc);
        // 发射器每次发射消耗 160，保留 320 才能在发射后剩 160。
        source.extract(source.mana() - 320);
        for (var at : List.of(far, edge, near)) {
            CraftEngineBlocks.remove(at.getBlock(), false);
            at.getBlock().getRelative(0, -1, 0).setType(Material.AIR);
        }
        removeSpreader(secondLoc);
        var mid = site.clone().add(0, 0, -3);
        var relay = spreader(mid, "mana_spreader");
        var end = site.clone().add(0, 0, -6);
        var pool = place(end, "mana_pool", ManaPoolController.class);
        source.serverTick();
        fly();
        check(source.mana() == 160 && relay.mana() == 160, "spreader did not relay src=" + source.mana()
                + " relay=" + relay.mana() + " pool=" + pool.mana() + " aim=" + source.aim());
        relay.serverTick();
        fly();
        check(pool.mana() == 160 && relay.mana() == 0, "relay target");
        removeSpreader(site);
        removeSpreader(mid);
        CraftEngineBlocks.remove(end.getBlock(), false);
    }

    private static void shootPlaced(Location site, SpreaderController source, Vector direction) {
        var dest = site.clone().add(direction.clone().multiply(2));
        var pool = place(dest, "mana_pool", ManaPoolController.class);
        var power = site.getBlock().getRelative(0, 0, 1);
        source.serverTick();
        var model = site.getWorld().getNearbyEntitiesByType(ItemDisplay.class, site.clone().toCenterLocation(), .45,
                d -> !d.isPersistent()).iterator().next();
        var front = model.getTransformation().getLeftRotation().transform(new org.joml.Vector3f(0, 0, 1));
        check(new Vector(front.x, front.y, front.z).distance(direction) < .0001, "nozzle " + front + " expected " + direction);
        if (source.variant().needsRedstone && direction.getX() == -1) {
            source.insert(159);
            power.setType(Material.REDSTONE_BLOCK);
            source.serverTick();
            check(source.mana() == 159, "undersized pulse");
            source.insert(321);
            ticks(source, 15);
            check(source.mana() == 480, "held signal retried after refill");
            power.setType(Material.AIR);
            source.serverTick();
            power.setType(Material.REDSTONE_BLOCK);
            source.serverTick();
            check(source.mana() == 320, "first rising edge");
            var bursts = BotaniaRuntime.tickBus().bursts();
            for (int t = 1; t <= 8; t++) {
                bursts.tick(List.of());
                if (t == 1 || t == 8) power.setType(Material.AIR);
                if (t == 2) power.setType(Material.REDSTONE_BLOCK);
                source.serverTick();
            }
            check(source.mana() == 320 && pool.mana() == 160, "in-flight edge queued or dropped first hit");
            power.setType(Material.REDSTONE_BLOCK);
            source.serverTick();
            check(source.mana() == 160, "missed second edge after impact at tick 9");
            fly();
            ticks(source, 30);
            check(pool.mana() == 320 && source.mana() == 160, "repeated while powered");
            power.setType(Material.AIR);
            source.serverTick();
            source.extract(160);
        } else {
            source.insert(source.variant().burst);
            if (source.variant().needsRedstone) power.setType(Material.REDSTONE_BLOCK);
            source.serverTick();
            fly();
            power.setType(Material.AIR);
            check(source.mana() == 0 && pool.mana() == source.variant().burst,
                    "missed pool " + source.variant() + " aim=" + direction + " src=" + source.mana() + " dst=" + pool.mana());
        }
        CraftEngineBlocks.remove(dest.getBlock(), false);
    }

    private static void aimAndShoot(Player player, Location site, SpreaderController source) {
        int rgb = switch (source.variant()) {
            case MANA, GAIA -> 0x20FF20;
            case ELVEN -> 0xFF45C4;
            case REDSTONE -> 0xFF2020;
        };
        var world = site.getWorld();
        var center = site.clone().toCenterLocation();
        var redstone = site.getBlock().getRelative(-1, 0, 0);
        player.setSneaking(true);
        player.getInventory().setItemInMainHand(BotaniaItems.create(BotaniaItems.WAND));
        try {
            for (int dy : new int[]{2, -2}) {
                var dest = site.clone().add(3, dy, -4);
                var pool = place(dest, "mana_pool", ManaPoolController.class);
                var before = pool.isOutputting();
                var select = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, player.getInventory().getItemInMainHand(),
                        site.getBlock(), BlockFace.EAST, EquipmentSlot.HAND, new Vector(.875, .5, .5));
                select.callEvent();
                check(select.isCancelled(), "select spreader");
                var target = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, player.getInventory().getItemInMainHand(),
                        dest.getBlock(), BlockFace.UP, EquipmentSlot.HAND, new Vector(.5, 1, .5));
                target.callEvent();
                check(target.isCancelled() && pool.isOutputting() == before && Math.signum(source.aim().getY()) == Math.signum(dy),
                        "wand target " + dy + " got " + source.aim());
                var saved = new CompoundTag();
                var expected = source.aim();
                source.saveCustomData(saved);
                source.rotate();
                source.loadCustomData(saved);
                check(source.aim().distance(expected) < .0001, "reloading yaw and pitch");
                source.serverTick();
                var model = world.getNearbyEntitiesByType(ItemDisplay.class, center, .45,
                        d -> !d.isPersistent()).iterator().next();
                var front = model.getTransformation().getLeftRotation().transform(new org.joml.Vector3f(0,0,1));
                check(new Vector(front.x,front.y,front.z).distance(source.aim()) < .0001, "pitch or yaw mismatch");
                ticks(source, 12);
                source.insert(source.variant().burst);
                if (source.variant().needsRedstone) redstone.setType(Material.REDSTONE_BLOCK);
                source.serverTick();
                check(source.mana() == 0, "launch " + source.variant() + " " + source.aim());
                var bursts = BotaniaRuntime.tickBus().bursts();
                for (int i = 0; i < 3; i++) bursts.tick(List.of());
                var wisps = world.getNearbyEntitiesByType(TextDisplay.class, center, 2).stream()
                        .sorted(java.util.Comparator.comparingDouble(d -> -d.getLocation().distanceSquared(center))).toList();
                check(wisps.size() == 3, "wisp count " + wisps.size());
                for (int i = 0; i < wisps.size(); i++) {
                    var wisp = wisps.get(i);
                    var text = wisp.text();
                    check(text instanceof net.kyori.adventure.text.TextComponent t && t.content().equals("\uE000")
                            && text.font() != null && text.font().asString().equals("botania:mana_burst")
                            && text.color() != null && text.color().value() == rgb, "wisp tint/font " + text);
                    check(!wisp.isPersistent() && wisp.getBillboard() == Display.Billboard.CENTER
                            && wisp.getBrightness().getBlockLight() == 15 && wisp.getBackgroundColor().asARGB() == 0
                            && Byte.toUnsignedInt(wisp.getTextOpacity()) == List.of(165,96,48).get(i)
                            && Math.abs(wisp.getTransformation().getScale().x * .2 - List.of(.24,.155,.095).get(i)) < .001,
                            "sprite rendering " + i);
                    var expectedAt = center.clone().add(source.aim().multiply(.6 * source.variant().speed - i * .1));
                    check(wisp.getLocation().distance(expectedAt) < .002, "tail spacing " + i);
                }
                for (int i = 0; i < 31 && pool.mana() == 0; i++) bursts.tick(List.of());
                check(pool.mana() == source.variant().burst && wisps.stream().noneMatch(Display::isValid),
                        "hit or wisp removal " + pool.mana());
                redstone.setType(Material.AIR);
                CraftEngineBlocks.remove(dest.getBlock(), false);
            }
        } finally {
            player.setSneaking(false);
            player.getInventory().clear();
        }
    }

    static int run(World world) {
        Location spot = new Location(world, 642, world.getMaxHeight() - 16, 640);
        int checked = 0;
        for (String name : List.of("mana_spreader", "elven_spreader", "gaia_spreader", "redstone_spreader")) {
            Key id = Key.of("botania", name);
            for (Direction direction : Direction.values()) {
                var spreader = SpreaderController.place(spot, id, direction);
                check(spreader != null && CraftEngineBlocks.isCustomBlock(spot.getBlock()) && placedSpreader(spot) == spreader,
                        "未注册发射器方块 " + id);
                try {
                    checkShape(spot);
                    spreader.serverTick();
                    var displays = world.getNearbyEntitiesByType(ItemDisplay.class, spot.clone().toCenterLocation(), .45, d -> !d.isPersistent());
                    if (displays.size() != 1) throw new IllegalStateException(id + " display count " + displays.size());
                    var display = displays.iterator().next();
                    var face = display.getTransformation().getLeftRotation().transform(new org.joml.Vector3f(0, 0, 1));
                    if (!BotaniaItems.isAny(display.getItemStack(), "botania:render/" + name)
                            || face.distance(direction.stepX(), direction.stepY(), direction.stepZ()) > .0001f) {
                        throw new IllegalStateException("Wrong model or aim " + id + " " + direction + " " + face);
                    }
                    long capacity = name.equals("gaia_spreader") ? 6400 : 1000;
                    spreader.insert(capacity + 1);
                    var saved = new CompoundTag();
                    spreader.saveCustomData(saved);
                    spreader.extract(capacity + 1);
                    spreader.loadCustomData(saved);
                    if (spreader.mana() != capacity) {
                        throw new IllegalStateException(id + " lost stored mana after reload: " + spreader.mana());
                    }
                    checked++;
                } finally {
                    DeviceChecks.removeSpreader(spot);
                }
            }
        }
        migrateFurniture(spot);
        return checked;
    }

    private static void checkShape(Location site) {
        var boxes = site.getBlock().getCollisionShape().getBoundingBoxes();
        check(boxes.size() == 1 && boxes.contains(new BoundingBox(.125, .125, .125, .875, .875, .875)),
                "发射器方块碰撞 " + boxes);
    }

    private static void migrateFurniture(Location site) {
        var id = Key.of("botania:gaia_spreader");
        var old = CraftEngineFurniture.place(site.clone().add(.5, 0, .5), id, "ground", false);
        check(old != null, "旧发射器家具放置");
        var root = new CompoundTag();
        var data = new CompoundTag();
        data.putLong("mana", 4321);
        data.putString("bound", "1,2,3");
        data.putDouble("yaw", 24);
        data.putDouble("pitch", -32);
        data.putInt("offset", 18);
        root.put("cebotania:spreader", data);
        old.controller.loadCustomData(root);
        var target = site.getBlock();
        target.setType(Material.STONE, false);
        check(!LegacyFurniture.migrate(old) && old.isValid() && old.baseEntity().isValid()
                && target.getType() == Material.STONE && placedSpreader(site) == null, "迁移覆盖了目标方块或移除了旧家具");
        target.setType(Material.AIR, false);
        check(LegacyFurniture.migrate(old) && !old.baseEntity().isValid(), "旧发射器家具未清理");
        var device = placedSpreader(site);
        var expected = new Location(null, 0, 0, 0, 42, -32).getDirection();
        check(device != null && device.variant() == SpreaderController.Variant.GAIA && device.mana() == 4321
                && device.aim().distance(expected) < .0001 && device.rotationOffset() == 18, "发射器迁移丢失数据");
        device.serverTick();
        removeSpreader(site);
        var center = site.clone().toCenterLocation();
        check(site.getWorld().getNearbyEntitiesByType(ItemDisplay.class, center, 1).isEmpty()
                && site.getWorld().getNearbyEntitiesByType(Item.class, center, 1).isEmpty(), "迁移残留模型或额外掉落");
    }
}
