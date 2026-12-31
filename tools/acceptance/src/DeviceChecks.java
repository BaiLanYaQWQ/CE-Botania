package acceptance;

import net.bailanya.cebotania.block.AnimatedTorchController;
import net.bailanya.cebotania.block.AvatarController;
import net.bailanya.cebotania.block.HourglassController;
import net.bailanya.cebotania.block.ManaBlockController;
import net.bailanya.cebotania.block.SpreaderController;
import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockHitResult;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.AnaloguePowerable;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static acceptance.BreweryChecks.click;

final class DeviceChecks {
    private static final int X = 712, Z = 712;

    static void run(JavaPlugin plugin, World world, Runnable next, Consumer<String> failure) throws Exception {
        var ce = BreweryChecks.createPlayer(world);
        var at = new Location(world, X, world.getMaxHeight() - 28, Z);
        world.getChunkAt(at);
        GardenChecks.loot(plugin, ce.platformPlayer(), at.clone().add(5, 0, 4));
        hourglass(plugin, ce, at);
        avatar(plugin, ce, at.clone().add(0, 0, 9));
        AutomationChecks.run(plugin, ce, world, () -> flowers(plugin, ce, at.clone().add(10, 0, 0), next, failure), failure);
    }

    static <T extends ManaBlockController> T place(Location site, String id, Class<T> type) {
        check(CraftEngineBlocks.place(site, Key.of("botania:" + id), false), "place " + id);
        var entity = BukkitAdaptor.adapt(site.getWorld()).storageWorld().getBlockEntityAtIfLoaded(pos(site));
        check(entity != null, "no entity " + id);
        var controller = entity.controller.get(type, 0);
        check(controller != null, "no controller " + id);
        return controller;
    }

    private static void hourglass(JavaPlugin plugin, BukkitServerPlayer ce, Location at) throws Exception {
        var timer = place(at, "hourglass", HourglassController.class);
        var side = at.clone().add(-1, 0, 0);
        var torch = place(side, "animated_torch", AnimatedTorchController.class);
        var wire = at.getBlock().getRelative(1, 0, 0);
        wire.getRelative(0, -1, 0).setType(Material.STONE);
        wire.setType(Material.REDSTONE_WIRE);
        torch.serverTick();
        check(torch.orientation() == Direction.NORTH && side.getBlock().getRelative(0, 0, 1).isBlockPowered(), "torch initial output");
        check(!click(ce, at, new ItemStack(Material.STONE)), "hourglass accepted stone");
        check(click(ce, at, new ItemStack(Material.SAND)) && timer.total() == 20, "sand insertion");
        check(click(ce, at, BotaniaItems.create(BotaniaItems.WAND)) && timer.locked(), "timer lock");
        click(ce, at, ItemStack.empty());
        check(timer.total() == 20 && click(ce, at, BotaniaItems.create(BotaniaItems.WAND)) && !timer.locked(), "locked removal");
        ticks(timer, 19);
        check(timer.elapsed() == 19 && power(wire) == 0, "early pulse");
        timer.serverTick();
        check(timer.flipped() && timer.elapsed() == 0 && timer.pulseTicks() == 4 && power(wire) == 15,
                "sand output " + power(wire) + " at " + timer.elapsed() + " pulse " + timer.pulseTicks());
        ticks(timer, 3);
        check(power(wire) == 15, "short pulse");
        timer.serverTick();
        ticks(torch, 4);
        check(power(wire) == 0 && torch.orientation() == Direction.SOUTH && side.getBlock().getRelative(0, 0, -1).isBlockPowered(),
                "pulse end or torch toggle");
        CraftEngineBlocks.remove(side.getBlock());
        var spreaderAt = at.clone().add(0, 0, 3);
        var spreader = spreader(spreaderAt, "redstone_spreader");
        spreader.insert(480);
        spreader.serverTick();
        var power = spreaderAt.getBlock().getRelative(1, 0, 0);
        power.setType(Material.REDSTONE_BLOCK);
        spreader.serverTick();
        fly();
        ticks(spreader, 20);
        ticks(timer, 20);
        check(!timer.moving() && timer.elapsed() == 4 && spreader.mana() == 320, "pulse pause/rising edge " + spreader.mana());
        power.setType(Material.AIR);
        spreader.serverTick();
        power.setType(Material.REDSTONE_BLOCK);
        spreader.serverTick();
        fly();
        check(timer.moving(), "pulse resume");
        power.setType(Material.AIR);
        removeSpreader(spreaderAt);
        for (Material type : List.of(Material.RED_SAND, Material.SOUL_SAND)) {
            int period = type == Material.RED_SAND ? 400 : 2400;
            check(click(ce, at, ItemStack.empty()) && click(ce, at, new ItemStack(type, 2)), "switch sand");
            check(timer.total() == period && timer.elapsed() == 0, "wrong stack duration " + type);
            ticks(timer, period - 1);
            check(power(wire) == 0 && timer.elapsed() == period - 1, "premature " + type);
            timer.serverTick();
            check(timer.elapsed() == 0 && power(wire) == 15, "no pulse " + type);
            ticks(timer, 4);
        }
        check(click(ce, at, ItemStack.empty()) && click(ce, at, BotaniaItems.create("botania:mana_powder", 2)), "insert powder");
        burst(at);
        ticks(timer, 50);
        check(timer.elapsed() == 1 && timer.total() == 2 && power(wire) == 0, "powder advanced by time");
        burst(at);
        timer.serverTick();
        check(timer.elapsed() == 0 && power(wire) == 15, "powder pulse");
        ticks(timer, 4);
        click(ce, at, ItemStack.empty());
        var upper = at.getBlock().getRelative(0, 1, 0);
        var lower = at.getBlock().getRelative(0, -1, 0);
        upper.setType(Material.HOPPER);
        lower.setType(Material.HOPPER);
        var input = ((org.bukkit.block.Hopper) upper.getState()).getInventory();
        var output = ((org.bukkit.block.Hopper) lower.getState()).getInventory();
        input.setItem(0, new ItemStack(Material.STONE));
        IncenseChecks.hopperTick(upper);
        check(timer.total() == 0 && input.contains(Material.STONE), "timer hopper accepted stone");
        input.setItem(0, new ItemStack(Material.SAND, 2));
        for (int i=0; i<30 && !input.isEmpty(); i++) IncenseChecks.hopperTick(upper);
        timer.serverTick();
        check(timer.total() == 40 && input.isEmpty(), "hopper input " + timer.total());
        IncenseChecks.hopperTick(lower);
        timer.serverTick();
        check(timer.total() == 20 && output.contains(Material.SAND), "hopper output " + timer.total());
        upper.setType(Material.AIR);
        output.clear();
        lower.setType(Material.AIR);
        check(ce.platformPlayer().breakBlock(at.getBlock()), "hourglass break failed");
        check(dropCount(at, "minecraft:sand") == 1, "sand lost or doubled");
        wire.setType(Material.AIR);
        wire.getRelative(0, -1, 0).setType(Material.AIR);
        plugin.getLogger().info("CE_ACCEPT HOURGLASS sand=20 red=2x200 soul=2x1200 powder=2 wire=15x4 lock pause resume torch=180 hopper=in,out drop=sand");
    }

    static int dropCount(Location at, String id) {
        return at.getWorld().getNearbyEntitiesByType(Item.class, at, 2).stream()
                .map(Item::getItemStack).filter(stack -> BotaniaItems.isAny(stack, id)).mapToInt(ItemStack::getAmount).sum();
    }

    static int power(Block wire) { return ((AnaloguePowerable) wire.getBlockData()).getPower(); }
    static void ticks(ManaBlockController controller, int count) {
        for (int i = 0; i < count; i++) controller.serverTick();
    }
    static void fly() {
        for (int i = 0; i < 30; i++) BotaniaRuntime.tickBus().bursts().tick(List.of());
    }
    static void burst(Location at) {
        var origin = at.clone().add(.5, .5, 3.5);
        check(BotaniaRuntime.tickBus().bursts().launch(origin, pos(origin), new Vector(0, 0, -1),
                SpreaderController.Variant.REDSTONE, 160), "launch");
        fly();
    }
    static SpreaderController spreader(Location at, String name) {
        var device = SpreaderController.place(at, Key.of("botania", name), Direction.NORTH);
        check(device != null && at.getBlock().isEmpty() && placedSpreader(at) == device, "place furniture " + name);
        return device;
    }
    static SpreaderController placedSpreader(Location at) {
        return SpreaderController.at(BukkitAdaptor.adapt(at.getWorld()).storageWorld(), pos(at));
    }
    static void removeSpreader(Location at) {
        var device = placedSpreader(at);
        check(device != null, "missing spreader at " + at);
        net.momirealms.craftengine.bukkit.api.CraftEngineFurniture.remove(device.furniture(), false, false);
        check(placedSpreader(at) == null, "spreader still registered");
    }
    static void ticks(SpreaderController device, int count) {
        for (int i = 0; i < count; i++) device.serverTick();
    }

    private static BlockPos pos(Location at) { return new BlockPos(at.getBlockX(), at.getBlockY(), at.getBlockZ()); }

    private static void avatar(JavaPlugin plugin, BukkitServerPlayer ce, Location at) throws Exception {
        var avatar = place(at, "avatar", AvatarController.class);
        var inv = ce.platformPlayer().getInventory();
        inv.clear();
        check(!click(ce, at, BotaniaItems.create("botania:water_rod")), "incompatible rod accepted");
        burst(at);
        check(avatar.mana() == 0 && avatar.room() == 0, "unarmed avatar charged");
        var rod = BotaniaItems.create("botania:dirt_rod");
        rod.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("验收")));
        check(click(ce, at, rod) && inv.getItemInMainHand().isEmpty(), "dirt rod consumed");
        var origin = at.clone().add(0, 0, 3);
        var spreader = spreader(origin, "mana_spreader");
        spreader.insert(160);
        spreader.serverTick();
        fly();
        check(avatar.mana() == 160 && spreader.mana() == 0, "avatar burst " + avatar.mana());
        var front = at.getBlock().getRelative(0, 0, -1);
        var redstone = at.getBlock().getRelative(1, 0, 0);
        redstone.setType(Material.REDSTONE_BLOCK);
        ticks(avatar, 100);
        check(!avatar.enabled() && avatar.elapsed() == 0 && avatar.mana() == 160 && front.isEmpty(), "avatar disabled");
        redstone.setType(Material.AIR);
        for (int i = 0; i < 1000 && front.isEmpty(); i++) avatar.serverTick();
        check(front.getType() == Material.DIRT && avatar.mana() == 85, "dirt not placed or cost wrong");
        ticks(avatar, 200);
        check(avatar.mana() == 85, "charged for blocked dirt");
        front.setType(Material.AIR);
        avatar.extract(11);
        ticks(avatar, 300);
        check(front.isEmpty() && avatar.mana() == 74, "insufficient dirt");
        check(click(ce, at, ItemStack.empty()) && inv.containsAtLeast(rod, 1) && avatar.rodId().isEmpty(), "rod metadata lost");
        burst(at);
        check(avatar.mana() == 74 && avatar.insert(200) == 0, "unarmed balance");
        check(click(ce, at, rod) && avatar.insert(6326) == 6326 && avatar.room() == 0, "soft cap");
        ticks(spreader, 10);
        spreader.insert(160);
        spreader.serverTick();
        check(spreader.mana() == 160, "full avatar requested mana");
        burst(at);
        check(avatar.mana() == 6560 && avatar.insert(20000) == 12640 && avatar.mana() == 19200, "in-flight cap");
        removeSpreader(origin);
        var saved = new CompoundTag();
        avatar.saveCustomData(saved);
        check(click(ce, at, ItemStack.empty()), "second removal");
        avatar.extract(19200);
        inv.clear();
        avatar.loadCustomData(saved);
        check(avatar.mana() == 19200 && click(ce, at, ItemStack.empty()) && inv.containsAtLeast(rod, 1), "avatar restore");
        for (String prefix : List.of("fire", "divining", "missile", "rainbow", "tornado")) {
            String key = "botania:" + prefix + "_rod";
            check(click(ce, at, BotaniaItems.create(key)) && avatar.rodId().equals(key), "insert " + key);
            long before = avatar.mana();
            ticks(avatar, prefix.equals("divining") ? 200 : 300);
            int cost = switch (prefix) { case "fire" -> 900; case "divining" -> 3000; default -> 0; };
            check(before - avatar.mana() == cost, "unexpected cost " + key + " " + (before-avatar.mana()));
            check(click(ce, at, ItemStack.empty()) && inv.containsAtLeast(BotaniaItems.create(key), 1), "return " + key);
        }
        var world = at.getWorld();
        var target = world.spawn(at.clone().add(.5, 1, -3), org.bukkit.entity.Zombie.class, e -> e.setAI(false));
        var effects = BotaniaRuntime.tickBus().avatarEffects();
        for (int t = 0; t < 45; t++) effects.tick();
        check(target.getFireTicks() <= 0, "early flame");
        effects.tick();
        check(target.getFireTicks() == 80, "flame not lit");
        effects.clear();
        target.setFireTicks(0);
        var before = avatar.mana();
        click(ce, at, BotaniaItems.create("botania:missile_rod"));
        ticks(avatar, 3);
        check(avatar.mana() == before - 40, "missile acquisition");
        for (int t = 0; t < 41; t++) effects.tick();
        check(target.getHealth() < 20, "no missile hit");
        target.remove();
        click(ce, at, ItemStack.empty());
        var jumper = TabletChecks.createPlayer(world);
        jumper.setGameMode(org.bukkit.GameMode.SURVIVAL);
        var handle = jumper.getClass().getMethod("getHandle").invoke(jumper);
        handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(handle, at.x() + .5, at.y(), at.z() - 3.5);
        SnowflakeChecks.connect(jumper);
        try {
            click(ce, at, BotaniaItems.create("botania:tornado_rod"));
            before = avatar.mana();
            jumper.setVelocity(new Vector(0, .42, 0));
            avatar.serverTick();
            check(avatar.mana() == before - 350 && Math.abs(jumper.getVelocity().getY() - 2.8) < .01,
                    "jump boost " + jumper.getVelocity() + " spent=" + (before-avatar.mana()));
            click(ce, at, ItemStack.empty());
            click(ce, at, BotaniaItems.create("botania:rainbow_rod"));
            before = avatar.mana();
            avatar.serverTick();
            var slab = at.getBlock().getRelative(0, -1, -4);
            check(avatar.mana() == before - 60 && CraftEngineBlocks.isCustomBlock(slab),
                    "bridge did not create 3x5 footprint, spent=" + (before-avatar.mana()));
            var segment = BotaniaRuntime.tickBus().find(world, slab.getX(), slab.getY(), slab.getZ(), ManaBlockController.class);
            check(segment != null, "missing bridge timer");
            ticks(segment, 9);
            avatar.serverTick();
            check(avatar.mana() == before - 64, "refresh single segment");
            click(ce, at, ItemStack.empty());
            ticks(segment, 12);
            check(slab.isEmpty(), "bridge did not expire");
        } finally { SnowflakeChecks.disconnect(jumper); }
        plugin.getLogger().info("CE_ACCEPT AVATAR_EFFECTS flame=46 missile=40,hit jump=350,2.8 bridge=60,refresh4,expire");
        click(ce, at, rod);
        check(ce.platformPlayer().breakBlock(at.getBlock()) && dropCount(at, "botania:dirt_rod") == 1, "rod lost or doubled");
        plugin.getLogger().info("CE_ACCEPT AVATAR rods=6 return=metadata redstone=stop dirt=75 blocked=0 low=74 cap=6400/19200 fire=900 divining=3000");
    }

    private static void flowers(JavaPlugin plugin, BukkitServerPlayer ce, Location start, Runnable next, Consumer<String> failure) {
        var player = ce.platformPlayer();
        var world = start.getWorld();
        var test = new LinkedHashMap<Block, String>();
        var invalid = start.getBlock().getRelative(0, 0, -4);
        var base = invalid.getRelative(0, -1, 0);
        var top = invalid.getRelative(0, 1, 0);
        for (boolean blocked : new boolean[] {false, true}) {
            base.setType(blocked ? Material.DIRT : Material.STONE);
            top.setType(blocked ? Material.STONE : Material.AIR);
            var id = "botania:red_double_flower";
            player.getInventory().setItemInMainHand(BotaniaItems.create(id));
            var hit = new BlockHitResult(new Vec3d(base.getX()+.5, invalid.getY(), base.getZ()+.5), Direction.UP, pos(base.getLocation()), false);
            var ctx = new UseOnContext(BukkitAdaptor.adapt(world), ce, InteractionHand.MAIN_HAND,
                    BukkitAdaptor.adapt(player.getInventory().getItemInMainHand()), hit);
            CraftEngineItems.byId(id).behavior().useOnBlock(ctx);
            check(invalid.isEmpty() && !player.getInventory().getItemInMainHand().isEmpty()
                    && top.getType() == (blocked ? Material.STONE : Material.AIR), "bad soil or blocked top " + blocked);
        }
        base.setType(Material.AIR);
        top.setType(Material.AIR);
        int i = 0;
        for (var color : DyeColor.values()) {
            var id = "botania:" + color.name().toLowerCase(Locale.ROOT) + "_double_flower";
            for (int half = 0; half < (i == 0 ? 3 : 2); half++) {
                var lower = start.clone().add(i * 4, 0, half * 5).getBlock();
                world.getChunkAt(lower);
                var upper = lower.getRelative(0, 1, 0);
                var soil = lower.getRelative(0, -1, 0);
                soil.setType(Material.GRASS_BLOCK);
                var stack = BotaniaItems.create(id);
                player.getInventory().setItemInMainHand(stack);
                var hit = new BlockHitResult(new Vec3d(soil.getX()+.5, lower.getY(), soil.getZ()+.5), Direction.UP, pos(soil.getLocation()), false);
                var context = new UseOnContext(BukkitAdaptor.adapt(world), ce, InteractionHand.MAIN_HAND,
                        BukkitAdaptor.adapt(player.getInventory().getItemInMainHand()), hit);
                var result = CraftEngineItems.byId(id).behavior().useOnBlock(context);
                check(result.success() && player.getInventory().getItemInMainHand().isEmpty(), "flower placement " + id + "/" + result);
                checkHalf(lower, id, "lower");
                checkHalf(upper, id, "upper");
                check(player.breakBlock(half == 0 ? lower : half == 1 ? upper : soil), "flower break " + id);
                test.put(lower, id);
            }
            i++;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                for (var entry : test.entrySet()) {
                    var lower = entry.getKey();
                    String label = entry.getValue() + " z=" + lower.getZ();
                    check(lower.isEmpty() && lower.getRelative(0, 1, 0).isEmpty(), "orphan " + label);
                    var items = world.getNearbyEntities(lower.getLocation().toCenterLocation(), 1.5, 2, 1.5).stream()
                            .filter(Item.class::isInstance).map(Item.class::cast).toList();
                    var drops = items.stream().map(Item::getItemStack).map(s -> BotaniaItems.idOf(s) + "*" + s.getAmount()).sorted().toList();
                    var expected = lower.getZ() == Z + 10 ? List.of(entry.getValue() + "*1", "minecraft:dirt*1")
                            : List.of(entry.getValue() + "*1");
                    check(drops.equals(expected), "flower drops " + label + " " + drops);
                    items.forEach(Item::remove);
                    lower.getRelative(0, -1, 0).setType(Material.AIR);
                }
                plugin.getLogger().info("CE_ACCEPT HIGH_FLOWERS colors=16 lower_break=16 upper_break=16 support_break=1 drops=one_each no_orphans");
                next.run();
            } catch (Exception ex) { failure.accept(ex.toString()); }
        }, 2L);
    }

    static void verifyUpgrade(World world, Location at) throws Exception {
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        var timer = storage.getBlockEntityAtIfLoaded(pos(at), false).controller.get(HourglassController.class, 0);
        var avatarAt = at.clone().add(2, 0, 0);
        var avatar = storage.getBlockEntityAtIfLoaded(pos(avatarAt), false).controller.get(AvatarController.class, 0);
        var torch = storage.getBlockEntityAtIfLoaded(pos(at.clone().add(4, 0, 0)), false).controller.get(AnimatedTorchController.class, 0);
        check(torch != null && avatar.elapsed() > 0, "legacy device not ticking");
        checkHalf(at.getBlock().getRelative(6, 1, 0), "botania:red_double_flower", "upper");
        check(at.getBlock().getRelative(8, 1, 0).getType() == Material.STONE, "legacy flower overwrote stone");
        var flag = at.getBlock().getRelative(10, 0, 0);
        if (flag.isEmpty()) {
            var ce = BreweryChecks.createPlayer(world);
            click(ce, at, new ItemStack(Material.RED_SAND, 2));
            ticks(timer, 57);
            timer.onBurst();
            click(ce, at, BotaniaItems.create(BotaniaItems.WAND));
            click(ce, avatarAt, BotaniaItems.create("botania:missile_rod"));
            avatar.insert(157);
            flag.setType(Material.STONE);
        }
        check(timer.total() == 400 && timer.elapsed() == 57 && !timer.moving() && timer.locked(), "legacy timer save");
        check(avatar.rodId().equals("botania:missile_rod") && avatar.mana() == 157, "legacy avatar save");
    }

    private static void checkHalf(Block block, String id, String half) {
        var state = CraftEngineBlocks.getCustomBlockState(block);
        check(state != null && state.owner().value().id().asString().equals(id)
                && state.getNbtToSave().getCompound("properties").getString("half", "").equalsIgnoreCase(half), "missing " + half + " " + state);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
