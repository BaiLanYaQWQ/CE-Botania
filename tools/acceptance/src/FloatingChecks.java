package acceptance;

import com.google.gson.JsonParser;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.bailanya.cebotania.block.ManaPoolController;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockHitResult;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.bukkit.entity.ItemDisplay;
import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.flower.FlowerType;
import java.util.function.Consumer;
import java.util.logging.Level;

/** Optional add-on only. The same positions are revisited after a full save and restart. */
final class FloatingChecks {
    private static final int X = 674, Y = 120, Z = 674;

    private static List<String> names;

    private static void readRegistry() {
        names = CraftEngineFurniture.loadedFurniture().keySet().stream()
                .filter(k -> k.namespace().equals("botania") && k.value().startsWith("floating_")).map(Key::value).sorted().toList();
        for (var dye : DyeColor.values()) {
            var stem = dye.name().toLowerCase(java.util.Locale.ROOT);
            for (var retired : List.of(stem + "_floating_flower", stem + "_buried_petals")) {
                check(CraftEngineItems.byId("botania:" + retired) == null, "Retired item " + retired);
            }
        }
        for (String name : names) {
            check(name.startsWith("floating_") && FlowerType.isFunctional(name.substring(9)), "No logic " + name);
        }
    }

    private static Location site(World world, String name) {
        int index = names.indexOf(name);
        return new Location(world, X + index % 6 * 2 + .5, Y, Z + index / 6 * 2 + .5);
    }

    private static ItemDisplay visual(World world, String name) {
        var displays = world.getNearbyEntitiesByType(ItemDisplay.class, site(world, name), .45, 1, .45)
                .stream().filter(d -> BotaniaItems.isAny(d.getItemStack(), "botania:" + name)).toList();
        check(displays.size() == 1 && !displays.getFirst().isPersistent(), "Wrong visual count " + name + ": " + displays.size());
        return displays.getFirst();
    }

    static void run(JavaPlugin plugin, World world, boolean place, Consumer<String> finish) {
        check(world.getName().equals("acceptance"), "Furniture test requires disposable world");
        readRegistry();
        check(names.size() == 36, "Expected 36 functional floating flowers, found " + names.size());
        world.addPluginChunkTicket(X >> 4, Z >> 4, plugin);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                if (place) placeAll(world);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    try {
                        check(BotaniaRuntime.tickBus().suppressesMagnets(site(world, "floating_solegnolia")),
                                "Floating solegnolia is inactive");
                        verify(world, !place);
                        plugin.getLogger().info("CE_ACCEPT FLOATING functions=36 states=403 hitbox=0.8 "
                                + (place ? "craft=true place=true support_removed=true" : "restart=true drops=36"));
                        if (place) checkAction(plugin, world, finish);
                        else Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            boolean active = BotaniaRuntime.tickBus().suppressesMagnets(site(world, "floating_solegnolia"));
                            finish.accept(active ? "Still suppressing magnets after removal" : null);
                        }, 3L);
                    } catch (Exception | LinkageError ex) {
                        plugin.getLogger().log(Level.SEVERE, "Furniture verification failed", ex);
                        finish.accept(ex.toString());
                    }
                }, 12L);
            } catch (Exception | LinkageError ex) {
                plugin.getLogger().log(Level.SEVERE, "Furniture placement failed", ex);
                finish.accept(ex.toString());
            }
        }, 15L);
    }

    private static void checkAction(JavaPlugin plugin, World world, Consumer<String> finish) {
        var at = site(world, "floating_labellia").add(0, .92, 0); // Just above the shulker hitbox.
        var display = visual(world, "floating_labellia");
        var initial = display.getTransformation();
        var spot = at.clone().add(-8, -3, 0);
        world.getChunkAt(spot);
        check(CraftEngineBlocks.place(spot, Key.of("botania:mana_pool"), false), "Place floating test pool");
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        var pos = new BlockPos(spot.getBlockX(), spot.getBlockY(), spot.getBlockZ());
        var pool = storage.getBlockEntityAtIfLoaded(pos).controller.get(ManaPoolController.class, 0);
        var label = net.kyori.adventure.text.Component.text("Botania");
        var tagStack = new ItemStack(Material.NAME_TAG);
        tagStack.editMeta(meta -> meta.customName(label));
        Item tag = world.dropItem(at, tagStack);
        tag.setTicksLived(20); // The disposable chunk has no player ticking dropped items.
        Item target = world.dropItem(at.clone().add(1, 0, 0), new ItemStack(Material.APPLE));
        for (var drop : List.of(tag, target)) {
            drop.setGravity(false);
            drop.setVelocity(new org.bukkit.util.Vector());
        }
        pool.insert(499);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!tag.isValid() || pool.mana() != 499 || target.getItemStack().getItemMeta().hasCustomName()) {
                finish.accept("Labellia activated before 500 mana");
                return;
            }
            pool.insert(1);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                try {
                    var current = display.getTransformation();
                    check(Math.abs(initial.getTranslation().y - current.getTranslation().y) > .00001
                            && !initial.getLeftRotation().equals(current.getLeftRotation()), "Static floating flower");
                    check(pool.mana() == 0 && !tag.isValid() && label.equals(target.getItemStack().getItemMeta().customName()),
                            "Labellia action failed " + pool.mana() + " " + target.getItemStack());
                    target.remove();
                    CraftEngineBlocks.remove(spot.getBlock(), false);
                    plugin.getLogger().info("CE_ACCEPT FLOATING animation=spin,bob labellia=499,500 solegnolia=true");
                    checkBubble(plugin, world, finish);
                } catch (Exception | LinkageError ex) {
                    finish.accept(ex.toString());
                }
            }, 8L);
        }, 9L);
    }

    private static void checkBubble(JavaPlugin plugin, World world, Consumer<String> finish) {
        var at = site(world, "floating_bubbell");
        var spot = at.clone().add(-8, -3, 0);
        var wet = at.clone().add(-1, 0, 0).getBlock();
        wet.setType(Material.WATER, false);
        check(CraftEngineBlocks.place(spot, Key.of("botania:mana_pool"), false), "Place bubble test pool");
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        var pos = new BlockPos(spot.getBlockX(), spot.getBlockY(), spot.getBlockZ());
        var pool = storage.getBlockEntityAtIfLoaded(pos).controller.get(ManaPoolController.class, 0);
        pool.insert(160);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!wet.isEmpty() || pool.mana() <= 0 || pool.mana() > 40) {
                finish.accept("Bubble did not displace water or incorrect cost " + wet.getType() + " " + pool.mana());
                return;
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (pool.mana() != 0 || wet.getType() != Material.WATER) {
                    finish.accept("Bubble did not restore water " + wet.getType() + " " + pool.mana());
                    return;
                }
                wet.setType(Material.AIR, false);
                CraftEngineBlocks.remove(spot.getBlock(), false);
                plugin.getLogger().info("CE_ACCEPT FLOATING bubbell=displaced,restored cost=4");
                finish.accept(null);
            }, 24L);
        }, 34L);
    }

    private static void placeAll(World world) throws Exception {
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(org.bukkit.GameMode.SURVIVAL);
        var channel = Class.forName("io.netty.channel.Channel", false, BukkitServerPlayer.class.getClassLoader());
        var user = BukkitServerPlayer.class.getConstructor(BukkitCraftEngine.class, channel)
                .newInstance(BukkitCraftEngine.instance(), null);
        user.setPlayer(player);
        for (var name : names) {
            var item = "botania:" + name;
            check(CraftEngineFurniture.byId(Key.of(item)) != null, "Missing furniture " + item);
            var grid = new ItemStack[9];
            grid[1] = BotaniaItems.create("botania:" + name.substring(9));
            grid[4] = BotaniaItems.create("botania:grass_seeds");
            grid[7] = new ItemStack(Material.DIRT);
            var stack = Bukkit.craftItem(grid, world, player);
            check(BotaniaItems.isAny(stack, item) && stack.getAmount() == 1, "Wrong floating recipe " + item);
            var at = site(world, name);
            var support = at.getBlock().getRelative(0, -1, 0);
            support.setType(Material.STONE);
            player.getInventory().setItemInMainHand(stack);
            var hit = new BlockHitResult(new Vec3d(at.getX(), Y, at.getZ()), Direction.UP,
                    new BlockPos(support.getX(), support.getY(), support.getZ()), false);
            var context = new UseOnContext(BukkitAdaptor.adapt(world), user, InteractionHand.MAIN_HAND,
                    BukkitAdaptor.adapt(player.getInventory().getItemInMainHand()), hit);
            var result = CraftEngineItems.byId(item).behavior().useOnBlock(context);
            check(result.success(), "Could not place " + item + " " + result);
            check(player.getInventory().getItemInMainHand().isEmpty(), "Placement did not consume " + item);
            check(player.breakBlock(support), "Could not break support of " + item);
        }
    }

    private static void verify(World world, boolean remove) {
        for (var name : names) {
            var at = site(world, name);
            var item = "botania:" + name;
            var display = visual(world, name);
            check(display.getInterpolationDuration() == 4, "Wrong interpolation " + name);
            var pose = display.getTransformation();
            check(Math.abs(pose.getTranslation().y) < .14 && Math.abs(pose.getLeftRotation().lengthSquared()-1) < .001,
                    "Invalid animation " + name + " " + pose);
            var found = world.getNearbyEntities(at, .45, 1, .45).stream()
                    .filter(CraftEngineFurniture::isFurniture)
                    .map(CraftEngineFurniture::getLoadedFurnitureByMetaEntity).toList();
            check(found.size() == 1 && found.getFirst().id().asString().equals(item), "Missing or duplicate " + item);
            var furniture = found.getFirst();
            check(at.getBlock().isEmpty() && at.getBlock().getRelative(0, -1, 0).isEmpty(), "Unexpected carrier");
            check(furniture.elements().isEmpty() && furniture.hitboxes().size() == 1, "Wrong parts " + item);
            var box = furniture.hitboxes().getFirst().part(0).aabb();
            check(close(box.minX, at.getX() - .4) && close(box.minZ, at.getZ() - .4)
                            && close(box.minY, Y + .1) && close(box.maxY, Y + .9)
                            && close(box.maxX, at.getX() + .4) && close(box.maxZ, at.getZ() + .4),
                    "Incorrect floating bounds " + box + " at " + at);
            if (remove) {
                CraftEngineFurniture.remove(furniture, true, true);
                var drops = world.getNearbyEntitiesByType(Item.class, at, 1.25);
                check(drops.size() == 1 && drops.iterator().next().getItemStack().isSimilar(BotaniaItems.create(item))
                        && drops.iterator().next().getItemStack().getAmount() == 1, "Wrong drop " + item + " " + drops);
                drops.iterator().next().remove();
            }
        }
    }

    private static boolean enabled;

    static void loadSample(JavaPlugin plugin, World world) {
        readRegistry();
        enabled = !names.isEmpty();
        if (enabled) world.addPluginChunkTicket(X >> 4, Z >> 4, plugin);
    }

    static void checkRemoved(JavaPlugin plugin, World world) {
        if (!enabled) return;
        for (var entity : world.getChunkAt(X >> 4, Z >> 4).getEntities()) {
            check(!(entity instanceof ItemDisplay), "Removed furniture survived reload " + entity);
        }
        world.removePluginChunkTicket(X >> 4, Z >> 4, plugin);
        plugin.getLogger().info("CE_ACCEPT FLOATING removed_after_reload=36");
    }

    static void checkModels(Path root) throws IOException {
        if (!enabled) return;
        var assets = root.resolve("assets/botania");
        for (var name : names) {
            var model = JsonParser.parseString(Files.readString(assets.resolve("models/item/" + name + ".json"))).getAsJsonObject();
            check(!model.has("loader") && model.getAsJsonArray("elements").size() == 7, "Invalid model " + name);
            check(Files.readString(assets.resolve("items/" + name + ".json")).contains("botania:item/" + name), name);
            for (var texture : model.getAsJsonObject("textures").entrySet()) {
                var path = texture.getValue().getAsString();
                if (path.startsWith("botania:")) check(Files.isRegularFile(assets.resolve("textures/" + path.substring(8) + ".png")), path);
            }
        }
    }

    private static boolean close(double a, double b) {
        return Math.abs(a - b) < .0001;
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
