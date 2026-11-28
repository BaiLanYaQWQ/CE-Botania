package acceptance;

import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.MagnetRings;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.PortableMana;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

final class MagnetRingChecks {
    private final JavaPlugin plugin;
    private final Consumer<String> done;
    private final Location feet;
    private final BaubleEquipment equipment = new BaubleEquipment();
    private final List<Item> drops = new ArrayList<>();
    private final List<Block> flowers = new ArrayList<>();
    private final List<Block> soil = new ArrayList<>();
    private Player player;
    private MagnetRings magnets;
    private BukkitTask botTicks;
    private boolean placedFloor;

    private MagnetRingChecks(JavaPlugin plugin, World world, Consumer<String> done) {
        this.plugin = plugin;
        this.feet = new Location(world, 735.5, world.getMaxHeight() - 30, 735.5);
        this.done = done;
    }

    static void run(JavaPlugin plugin, World world, Consumer<String> done) {
        var checks = new MagnetRingChecks(plugin, world, done);
        checks.guard(() -> {
            var floor = checks.feet.clone().subtract(0, 1, 0).getBlock();
            require(floor.isEmpty(), "Magnet fixture floor is occupied");
            floor.setType(Material.STONE, false);
            checks.placedFloor = true;
            var creatorType = Class.forName("org.leavesmc.leaves.entity.bot.BotCreator");
            var creator = creatorType.getMethod("of", String.class, Location.class)
                    .invoke(null, "CeMagnetCheck", checks.feet);
            checks.player = (Player) creatorType.getMethod("spawn").invoke(creator);
            require(checks.player != null, "Could not spawn Leaves magnet player");
            checks.player.setGameMode(GameMode.SURVIVAL);
            checks.player.teleport(checks.feet);
            checks.magnets = Arrays.stream(PlayerDropItemEvent.getHandlerList().getRegisteredListeners())
                    .map(RegisteredListener::getListener).filter(MagnetRings.class::isInstance)
                    .map(MagnetRings.class::cast).findFirst().orElseThrow();
            // Leaves omits bots from Bukkit's online player list. Supply the same per-player tick.
            if (!Bukkit.getOnlinePlayers().contains(checks.player)) {
                checks.botTicks = Bukkit.getScheduler().runTaskTimer(plugin, () -> checks.magnets.tick(checks.player), 1, 1);
            }
            checks.checkRange(BaubleEquipment.MAGNET_RING, 6);
        });
    }

    private void checkRange(String id, int range) {
        var inventory = player.getInventory();
        var ring = BotaniaItems.create(id);
        require(BaubleEquipment.isRing(ring), "Unregistered magnet ring " + id);
        inventory.setItem(9, ring);
        var edge = drop(range, 0, 0, Material.EMERALD);
        // Item entities are 0.25 blocks wide. The first box overlaps by 1/64 block.
        var sliver = drop(-range - 0.125 + 1.0 / 64, 0, 0, Material.IRON_INGOT);
        var tangent = drop(range + 0.125, 0, -2, Material.GOLD_INGOT);
        var outside = drop(0, 0, -range - 0.25, Material.DIAMOND);
        var corner = drop(range, range - 0.125, range, Material.FLINT);

        magnets.tick(player);
        require(still(edge), id + " attracted a drop from inventory");
        require(Bukkit.dispatchCommand(player, "baubles"), "Could not open bauble menu");
        click(9);
        require(equipment.hasEquipped(player, id) && inventory.getItem(9) == null, "Menu failed to equip " + id);
        player.closeInventory();
        magnets.tick(player);
        require(pulled(edge) && pulled(sliver) && pulled(corner), id + " missed an overlapping hitbox");
        require(still(tangent) && still(outside), id + " attracted a touching or disjoint hitbox");

        var tablet = BotaniaItems.create("botania:mana_tablet");
        require(PortableMana.setStored(tablet, 1), "Could not set tablet balance");
        inventory.setItemInOffHand(tablet);
        edge.setVelocity(new Vector());
        magnets.tick(player);
        require(pulled(edge) && PortableMana.stored(inventory.getItemInOffHand()) == 1, id + " used mana");
        inventory.setItemInOffHand(null);

        // Allow actual server ticks to move the items from rest and deliver them to the player.
        for (var item : drops) {
            item.setVelocity(new Vector());
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> guard(() -> {
            require(!edge.isValid() && inventory.contains(Material.EMERALD)
                            && !sliver.isValid() && inventory.contains(Material.IRON_INGOT)
                            && !corner.isValid() && inventory.contains(Material.FLINT),
                    id + " failed boundary pickup; player=" + player.getLocation().toVector()
                            + " onlineList=" + Bukkit.getOnlinePlayers().contains(player)
                            + " edge=" + edge.getLocation().toVector() + " sliver=" + sliver.getLocation().toVector()
                            + " corner=" + corner.getLocation().toVector() + " inventory=" + inventory.all(Material.EMERALD));
            require(tangent.isValid() && still(tangent) && outside.isValid() && still(outside),
                    id + " moved drops beyond the boundary during scheduled ticks");
            require(Bukkit.dispatchCommand(player, "baubles"), "Could not reopen bauble menu");
            click(3);
            require(!equipment.hasEquipped(player, id) && inventory.containsAtLeast(ring, 1),
                    "Menu failed to remove " + id);
            player.closeInventory();
            var near = drop(range - 1, 0, 0, Material.COPPER_INGOT);
            magnets.tick(player);
            require(still(near), id + " attracted a fresh drop after removal");
            clearDrops();
            inventory.clear();
            if (range == 6) {
                checkRange(BaubleEquipment.GREATER_MAGNET_RING, 16);
            } else {
                checkCooldown();
                clearDrops();
                startSolegnolias();
            }
        }), 90L);
    }

    private void checkCooldown() throws ReflectiveOperationException {
        // Leaves suppresses PlayerEvent dispatch for bots. Use a native ServerPlayer for the drop event.
        Player wearer = TabletChecks.createPlayer(feet.getWorld());
        wearer.setGameMode(GameMode.SURVIVAL);
        var handle = wearer.getClass().getMethod("getHandle").invoke(wearer);
        handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(handle, feet.getX(), feet.getY(), feet.getZ());
        equipment.set(wearer, 0, BotaniaItems.create(BaubleEquipment.GREATER_MAGNET_RING));
        equipment.set(wearer, 1, BotaniaItems.create(BaubleEquipment.MAGNET_RING));
        var near = drop(5, 0, 0, Material.COBBLESTONE);
        var far = drop(12, 0, 0, Material.FLINT);
        var tossed = drop(0, 0, 3, Material.STICK);
        require(new PlayerDropItemEvent(wearer, tossed).callEvent(), "Test player drop was cancelled");
        magnets.tick(wearer);
        require(pulled(near) && still(far), "Dropping an item should cool down only the first magnet ring: near="
                + near.getVelocity() + " far=" + far.getVelocity() + " player=" + wearer.getLocation().toVector()
                + " nearDelay=" + near.getPickupDelay() + " farDelay=" + far.getPickupDelay());
        var cooling = equipment.get(wearer, 0);
        equipment.set(wearer, 0, null);
        for (int tick = 0; tick < 100; tick++) {
            magnets.tick(wearer);
        }
        equipment.set(wearer, 0, cooling);
        wearer.setSneaking(true);
        near.setVelocity(new Vector());
        for (int tick = 0; tick < 98; tick++) {
            magnets.tick(wearer);
        }
        require(still(near) && still(far), "Sneaking did not suspend attraction");
        wearer.setSneaking(false);
        magnets.tick(wearer);
        require(still(far), "Magnet cooldown expired before 100 worn ticks");
        magnets.tick(wearer);
        require(pulled(far), "Greater magnet did not resume after 100 worn ticks");
    }

    private void startSolegnolias() {
        // Both test axes cross a chunk edge. Separate the two flowers so their fields cannot overlap.
        placeFlower("solegnolia", 16);
        placeFlower("solegnolia_chibi", -16);
        Bukkit.getScheduler().runTaskLater(plugin, () -> guard(() -> checkFlowerPhase(0)), 2L);
    }

    private void placeFlower(String id, int zOffset) {
        var block = feet.getBlock().getRelative(0, 0, zOffset);
        var support = block.getRelative(BlockFace.DOWN);
        require(block.isEmpty() && support.isEmpty() && block.getRelative(BlockFace.NORTH).isEmpty(),
                "Occupied Solegnolia fixture");
        support.setType(Material.DIRT);
        soil.add(support);
        require(CraftEngineBlocks.place(block.getLocation(), Key.of("botania", id), false), "Could not place " + id);
        flowers.add(block);
    }

    private void checkFlowerPhase(int phase) {
        boolean powered = phase == 1;
        for (Block flower : flowers) {
            String id = CraftEngineBlocks.getCustomBlockState(flower).owner().value().id().asString();
            require((flower.getBlockPower() > 0) == powered, id + " unexpected redstone signal in phase " + phase);
            int range = switch (id) {
                case "botania:solegnolia" -> 5;
                case "botania:solegnolia_chibi" -> 1;
                default -> throw new IllegalStateException("Missing Solegnolia fixture: " + id);
            };
            Location center = flower.getLocation().add(0.5, 0.5, 0.5);
            Location unprotected = center.clone().add(range + 2, 0, 0);
            for (String ring : List.of(BaubleEquipment.MAGNET_RING, BaubleEquipment.GREATER_MAGNET_RING)) {
                equipment.set(player, 0, BotaniaItems.create(ring));
                String scenario = id + " " + ring + " phase=" + phase;
                for (double offset : new double[]{-1.0 / 64, 0, 1.0 / 64}) {
                    var sample = center.clone().add(range + offset, 0, 0);
                    checkBothPositions(sample, unprotected, powered || offset > 0, scenario + " offset=" + offset);
                }
                // Inside the radius on each individual axis, outside the 3D sphere.
                var diagonal = center.clone().add(0.75 * range, 0.75 * range, 0);
                checkBothPositions(diagonal, unprotected, true, scenario + " diagonal");
            }
            plugin.getLogger().info("CE_ACCEPT SOLEGNOLIA flower=" + id + " radius=" + range + " phase=" + phase
                    + " powered=" + powered + " rings=normal,greater subjects=player,item"
                    + " probes=inside_1/64,boundary,outside_1/64,diagonal");
        }
        if (phase == 2) {
            finish(null);
            return;
        }
        for (Block flower : flowers) {
            flower.getRelative(BlockFace.NORTH).setType(powered ? Material.AIR : Material.REDSTONE_BLOCK);
        }
        // Let the production TickBus observe the new signal before testing either ring.
        Bukkit.getScheduler().runTaskLater(plugin, () -> guard(() -> checkFlowerPhase(phase + 1)), 2L);
    }

    private void checkBothPositions(Location sample, Location unprotected, boolean expectPull, String scenario) {
        checkFlowerPull(sample, unprotected, expectPull, scenario + " wearer");
        checkFlowerPull(unprotected, sample, expectPull, scenario + " item");
    }

    private void checkFlowerPull(Location wearer, Location spot, boolean expectPull, String scenario) {
        require(player.teleport(wearer) && player.getLocation().distanceSquared(wearer) < 1e-12,
                "Could not position player for " + scenario);
        var item = spot.getWorld().dropItem(spot, new ItemStack(Material.EMERALD));
        try {
            item.setPickupDelay(0);
            item.setGravity(false);
            item.setVelocity(new Vector());
            magnets.tick(player);
            var towardWearer = wearer.clone().add(0, 0.75, 0).toVector().subtract(item.getBoundingBox().getCenter());
            require(expectPull ? item.getVelocity().dot(towardWearer) > 0 : still(item),
                    scenario + " expected attraction=" + expectPull + ", velocity=" + item.getVelocity());
        } finally {
            item.remove();
        }
    }

    private Item drop(double x, double y, double z, Material material) {
        var spot = feet.clone().add(x, 0.75 + y, z);
        spot.getChunk().load();
        var item = spot.getWorld().dropItem(spot, new ItemStack(material));
        item.setGravity(false);
        item.setVelocity(new Vector());
        item.setPickupDelay(0);
        drops.add(item);
        return item;
    }

    private boolean pulled(Item item) {
        var direction = feet.clone().add(0, 0.75, 0).toVector().subtract(item.getBoundingBox().getCenter());
        return direction.normalize().multiply(0.45).distance(item.getVelocity()) < 0.00001;
    }

    private static boolean still(Item item) {
        return item.getVelocity().lengthSquared() < 1e-12;
    }

    private void click(int rawSlot) {
        var event = new InventoryClickEvent(player.getOpenInventory(), InventoryType.SlotType.CONTAINER,
                rawSlot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        event.callEvent();
        require(event.isCancelled(), "Bauble menu did not handle slot " + rawSlot);
    }

    private void clearDrops() {
        drops.forEach(Item::remove);
        drops.clear();
    }

    private void guard(Checked action) {
        try {
            action.run();
        } catch (Exception | LinkageError failure) {
            finish(failure.toString());
        }
    }

    private void finish(String failure) {
        if (botTicks != null) {
            botTicks.cancel();
        }
        clearDrops();
        if (player != null) {
            try {
                Class.forName("org.leavesmc.leaves.entity.bot.Bot").getMethod("remove", boolean.class)
                        .invoke(player, false);
            } catch (ReflectiveOperationException e) {
                failure = e.toString();
            }
        }
        for (Block flower : flowers) {
            flower.getRelative(BlockFace.NORTH).setType(Material.AIR);
            CraftEngineBlocks.remove(flower, false);
        }
        soil.forEach(block -> block.setType(Material.AIR));
        if (placedFloor) {
            feet.clone().subtract(0, 1, 0).getBlock().setType(Material.AIR, false);
        }
        if (failure == null) {
            plugin.getLogger().info("CE_ACCEPT MAGNET_RINGS ranges=6,16 edge_pickup=true sliver=true corner=true"
                    + " tangent=false outside=false zero_mana=true one_mana_preserved=true unequipped=true"
                    + " menu=true cooldown_worn_ticks=100 independent=true");
        }
        done.accept(failure);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    @FunctionalInterface
    private interface Checked {
        void run() throws ReflectiveOperationException;
    }
}
