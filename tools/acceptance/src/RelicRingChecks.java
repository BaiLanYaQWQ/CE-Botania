package acceptance;

import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.listener.TerraShatterer;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.PortableMana;
import net.bailanya.cebotania.relic.OdinRing;
import net.bailanya.cebotania.relic.RelicBinding;
import net.bailanya.cebotania.relic.RelicDice;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.util.ConcurrentChainedUUID2ReferenceHashTable;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.function.Consumer;

final class RelicRingChecks {
    static void run(JavaPlugin plugin, World world, Runnable next, Consumer<String> fail) throws ReflectiveOperationException {
        var player = TabletChecks.createPlayer(world);
        var handle = player.getClass().getMethod("getHandle").invoke(player);
        BeltPendantChecks.clientLoaded(handle);
        player.setGameMode(GameMode.SURVIVAL);
        Block base = world.getBlockAt(1260, 180, 1260);
        base.getChunk().load();
        handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(handle, 1260.5, 183.0, 1260.5);
        var gear = new BaubleEquipment();
        checkOdin(world, player, gear);
        var protectedPlacement = base.getRelative(0, 1, 2);
        var protectedOre = base.getRelative(1, 0, 1);
        var protection = new Listener() {
            @EventHandler public void place(BlockPlaceEvent event) {
                if (event.getBlock().equals(protectedPlacement)) event.setCancelled(true);
            }
            @EventHandler public void breakBlock(BlockBreakEvent event) {
                if (event.getBlock().equals(protectedOre)) event.setCancelled(true);
            }
        };
        Bukkit.getPluginManager().registerEvents(protection, plugin);
        try {
            checkLoki(player, gear, base);
            prepareThor(player, gear, base);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                try {
                    check(base.getRelative(1, 0, 0).isEmpty() && base.getRelative(1, -1, 0).isEmpty(),
                            "Thor three-axis mining origin=" + base.getType() + " upper=" + base.getRelative(BlockFace.UP).getType()
                                    + " side=" + base.getRelative(1, 0, 0).getType() + " lower=" + base.getRelative(1, -1, 0).getType()
                                    + " mana=" + PortableMana.stored(player.getInventory().getItem(8)));
                    check(protectedOre.getType() == Material.STONE, "Thor broke protected block");
                    check(PortableMana.stored(player.getInventory().getItem(8)) == 700, "Thor mana per successful block");
                    plugin.getLogger().info("CE_ACCEPT RELIC_RINGS binding=owner odin=health20,unique,immune,clear"
                            + " loki=select,persist,place,mana,protection thor=rank,three_axes,mana,protection");
                    next.run();
                } catch (Throwable failure) {
                    fail.accept(failure.toString());
                } finally {
                    HandlerList.unregisterAll(protection);
                }
            }, 2L);
        } catch (Throwable failure) {
            HandlerList.unregisterAll(protection);
            fail.accept(failure.toString());
        }
    }

    private static void checkOdin(World world, Player player, BaubleEquipment gear) throws ReflectiveOperationException {
        var inventory = player.getInventory();
        inventory.setItem(9, BotaniaItems.create(RelicDice.ODIN));
        RelicBinding.tick(player);
        var ring = inventory.getItem(9);
        check(RelicDice.isOwnedBy(ring, player), "Odin first holder");
        var other = TabletChecks.createPlayer(world);
        try {
            gear.set(other, 0, ring);
            throw new AssertionError("foreign Odin equipped");
        } catch (IllegalArgumentException expected) {
            check(gear.ownedRingSlot(other, RelicDice.ODIN) < 0, "foreign Odin stored");
        }
        var health = player.getAttribute(Attribute.MAX_HEALTH);
        double initial = health.getValue();
        gear.set(player, 0, ring);
        gear.set(player, 1, ring);
        check(health.getValue() == initial + 20, "Odin duplicate modifier");
        for (var type : List.of(DamageType.DROWN, DamageType.FALL, DamageType.IN_WALL, DamageType.STARVE,
                DamageType.FLY_INTO_WALL, DamageType.LAVA, DamageType.FIREBALL, DamageType.CAMPFIRE)) {
            check(damage(player, type).isCancelled(), "Odin immunity " + type.getKey());
        }
        check(!damage(player, DamageType.PLAYER_ATTACK).isCancelled(), "Odin suppressed normal damage");
        player.setFireTicks(40);
        new OdinRing(gear).tick(player);
        check(player.getFireTicks() == 0, "Odin flame persisted");
        player.setHealth(initial + 15);
        gear.set(player, 0, null);
        check(health.getValue() == initial + 20, "Odin cleared while second copy worn");
        gear.set(player, 1, null);
        check(health.getValue() == initial && player.getHealth() == initial
                && !damage(player, DamageType.FALL).isCancelled(), "Odin unequip cleanup");
        inventory.clear();
    }

    private static EntityDamageEvent damage(Player player, DamageType type) {
        var event = new EntityDamageEvent(player, EntityDamageEvent.DamageCause.CUSTOM,
                DamageSource.builder(type).build(), 2);
        event.callEvent();
        return event;
    }

    private static void checkLoki(Player player, BaubleEquipment gear, Block base) throws ReflectiveOperationException {
        gear.set(player, 0, BotaniaItems.create(RelicDice.LOKI));
        var east = base.getRelative(2, 0, 0);
        var south = base.getRelative(0, 0, 2);
        for (var block : List.of(base, east, south)) block.setType(Material.STONE);
        player.setSneaking(true);
        click(player, base);
        click(player, east);
        click(player, south);
        click(player, base);
        var ring = ItemStack.deserializeBytes(gear.get(player, 0).serializeAsBytes());
        gear.set(player, 0, null);
        gear.set(player, 0, ring);
        check(gear.loki().miningTargets(player, base).equals(List.of(east, south)), "Loki persisted offsets");
        var tablet = BotaniaItems.create("botania:mana_tablet");
        PortableMana.setStored(tablet, 4);
        var inventory = player.getInventory();
        inventory.setItem(8, tablet);
        inventory.setItemInMainHand(ItemStack.of(Material.DIRT, 4));
        click(player, base);
        check(east.getRelative(BlockFace.UP).getType() == Material.DIRT && south.getRelative(BlockFace.UP).isEmpty(),
                "Loki native placement or protection");
        check(inventory.getItemInMainHand().getAmount() == 3 && PortableMana.stored(inventory.getItem(8)) == 3,
                "Loki material or mana charged for a cancelled placement");
        east.getRelative(BlockFace.UP).setType(Material.AIR);
        checkCustomPlacement(player, base, east, south);
        gear.set(player, 0, null);
        inventory.clear();
        CraftEngineBlocks.remove(east.getRelative(BlockFace.UP));
    }

    @SuppressWarnings("unchecked")
    private static void checkCustomPlacement(Player player, Block base, Block east, Block south)
            throws ReflectiveOperationException {
        var network = BukkitNetworkManager.instance();
        var usersField = BukkitNetworkManager.class.getDeclaredField("onlineUsers");
        usersField.setAccessible(true);
        var users = (ConcurrentChainedUUID2ReferenceHashTable<BukkitServerPlayer>) usersField.get(network);
        var channel = Class.forName("io.netty.channel.Channel", false, BukkitServerPlayer.class.getClassLoader());
        var ce = BukkitServerPlayer.class.getConstructor(BukkitCraftEngine.class, channel)
                .newInstance(BukkitCraftEngine.instance(), null);
        ce.setPlayer(player);
        var lastInteraction = BukkitServerPlayer.class.getDeclaredField("lastSuccessfulInteraction");
        lastInteraction.setAccessible(true);
        lastInteraction.setInt(ce, -1);
        users.put(player.getUniqueId(), ce);
        try {
            var inventory = player.getInventory();
            inventory.setItemInMainHand(BotaniaItems.create("botania:livingwood", 4));
            click(player, base);
            for (Block support : List.of(east, base)) {
                var custom = CraftEngineBlocks.getCustomBlockState(support.getRelative(BlockFace.UP));
                check(custom != null && custom.owner().value().id().toString().startsWith("botania:livingwood"),
                        "Loki CraftEngine placement at " + support.getLocation() + " held="
                                + inventory.getItemInMainHand().getAmount() + " mana="
                                + PortableMana.stored(inventory.getItem(8)) + " used=" + ce.hasInteractionInThisTick());
            }
            check(south.getRelative(BlockFace.UP).isEmpty() && inventory.getItemInMainHand().getAmount() == 2
                            && PortableMana.stored(inventory.getItem(8)) == 2,
                    "Loki CraftEngine placement protection or mana");
        } finally {
            users.remove(player.getUniqueId(), ce);
            CraftEngineBlocks.remove(base.getRelative(BlockFace.UP));
        }
    }

    private static void prepareThor(Player player, BaubleEquipment gear, Block base) {
        gear.set(player, 0, BotaniaItems.create(RelicDice.THOR));
        var pick = BotaniaItems.create(TerraShatterer.ID);
        var tablet = BotaniaItems.create("botania:mana_tablet");
        PortableMana.setStored(pick, 10_100);
        PortableMana.setStored(tablet, 1000);
        var inventory = player.getInventory();
        inventory.setItemInMainHand(pick);
        inventory.setItem(8, tablet);
        click(player, null);
        check(inventory.getItemInMainHand().getPersistentDataContainer().has(
                new org.bukkit.NamespacedKey("cebotania", "terra_pick_active")), "Thor fixture did not enable mining mode");
        player.setSneaking(false);
        player.setRotation(0, 90);
        base.getRelative(BlockFace.UP).setType(Material.AIR);
        base.getRelative(2, 0, 0).setType(Material.AIR);
        base.getRelative(0, 0, 2).setType(Material.AIR);
        for (var block : List.of(base, base.getRelative(1, 0, 0), base.getRelative(1, -1, 0), base.getRelative(1, 0, 1))) {
            block.setType(Material.STONE);
        }
        var hit = player.rayTraceBlocks(10, org.bukkit.FluidCollisionMode.NEVER);
        check(hit != null && base.equals(hit.getHitBlock()), "Thor fixture ray mismatch " + hit);
        check(player.breakBlock(base), "Thor origin break");
    }

    private static void click(Player player, Block block) {
        var item = player.getInventory().getItemInMainHand();
        var event = new PlayerInteractEvent(player, block == null ? Action.RIGHT_CLICK_AIR : Action.RIGHT_CLICK_BLOCK,
                item.isEmpty() ? null : item, block, block == null ? BlockFace.SELF : BlockFace.UP,
                EquipmentSlot.HAND, block == null ? null : new Vector(0.5, 1, 0.5));
        event.callEvent();
    }

    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
}
