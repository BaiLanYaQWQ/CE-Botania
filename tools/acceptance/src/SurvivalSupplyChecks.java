package acceptance;

import io.papermc.paper.event.block.BlockPreDispenseEvent;
import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.flower.FlowerType;
import net.bailanya.cebotania.flower.FunctionalFlowers;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

final class SurvivalSupplyChecks {
    static void run(World world) throws Exception {
        var site = new Location(world, 940, world.getMaxHeight() - 20, 940);
        world.getChunkAt(site);
        var end = Bukkit.getWorlds().stream().filter(w -> w.getEnvironment() == World.Environment.THE_END)
                .findFirst().orElseThrow();
        bottles(end);
        var ordinary = TabletChecks.createPlayer(world);
        ordinary.getInventory().setItemInOffHand(new ItemStack(Material.GLASS_BOTTLE));
        click(ordinary);
        check(ordinary.getInventory().getItemInOffHand().getType() == Material.GLASS_BOTTLE, "overworld bottle");
        lotuses(site, "mana_pool");
        lotuses(site, "diluted_pool");
        lotuses(site, "creative_pool");
        transfers(site.getBlock());
    }

    private static void bottles(World world) throws Exception {
        var at = new Location(world, 20.5, world.getMaxHeight() - 15, 20.5, 0, 0);
        world.getChunkAt(at);
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.SURVIVAL);
        var handle = player.getClass().getMethod("getHandle").invoke(player);
        handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(handle, at.getX(), at.getY(), at.getZ());
        player.setRotation(0, 0);
        var inv = player.getInventory();
        inv.setItemInOffHand(new ItemStack(Material.GLASS_BOTTLE, 2));
        var cloud = world.spawn(at, AreaEffectCloud.class, e -> {
            e.setRadius(3);
            e.setParticle(Particle.DRAGON_BREATH, 1f);
        });
        check(player.getLocation().distanceSquared(at) < .01 && world.getNearbyEntities(player.getBoundingBox().expand(3.5)).contains(cloud),
                "breath fixture is outside the player's area: " + player.getLocation() + " / " + cloud.getLocation());
        click(player);
        check(inv.getItemInOffHand().getAmount() == 2, "dragon breath should win");
        cloud.remove();
        var water = player.getEyeLocation().add(0, 0, 2).getBlock();
        water.setType(Material.WATER, false);
        click(player);
        check(inv.getItemInOffHand().getAmount() == 2, "water should win");
        water.setType(Material.AIR, false);
        click(player);
        check(inv.getItemInOffHand().getAmount() == 1 && BotaniaItems.isAny(inv.getItem(0), "botania:ender_air_bottle"), "End bottle pickup");
        var essence = BotaniaItems.create("botania:life_essence");
        var ingot = BotaniaItems.create("botania:elementium_ingot");
        var feather = new ItemStack(Material.FEATHER);
        var tiara = Bukkit.craftItem(new ItemStack[]{essence,essence,essence, ingot,essence,ingot,
                feather,inv.getItem(0),feather}, world, player);
        check(BotaniaItems.isAny(tiara, "botania:flight_tiara"), "tiara from bottled End air");
        var block = at.getBlock().getRelative(3,0,0);
        block.setType(Material.DISPENSER, false);
        var data = (Directional) block.getBlockData();
        data.setFacing(BlockFace.EAST);
        block.setBlockData(data, false);
        var dispenser = (Container) block.getState();
        dispenser.getInventory().setItem(0, new ItemStack(Material.GLASS_BOTTLE));
        new BlockPreDispenseEvent(block, dispenser.getInventory().getItem(0), 0).callEvent();
        check(BotaniaItems.isAny(dispenser.getInventory().getItem(0), "botania:ender_air_bottle"), "End dispenser pickup");
        block.setType(Material.AIR, false);
    }

    private static void click(Player player) {
        new PlayerInteractEvent(player, Action.RIGHT_CLICK_AIR, player.getInventory().getItemInOffHand(),
                null, BlockFace.SELF, EquipmentSlot.OFF_HAND).callEvent();
    }

    private static void lotuses(Location site, String id) {
        check(CraftEngineBlocks.place(site, Key.of("botania", id), false), "pool " + id);
        var world = site.getWorld();
        var store = BukkitAdaptor.adapt(world).storageWorld();
        var pool = store.getBlockEntityAtIfLoaded(new BlockPos(site.getBlockX(), site.getBlockY(), site.getBlockZ()))
                .controller.get(ManaPoolController.class, 0);
        var at = site.clone().add(.5,.25,.5);
        for (String lotus : new String[]{"black_lotus","blacker_lotus"}) {
            var drop = world.dropItem(at, BotaniaItems.create("botania:" + lotus, 2));
            pool.setMana(0);
            pool.serverTick();
            check(drop.getItemStack().getAmount() == 2, "empty or creative pool consumed lotus");
            if (!id.equals("creative_pool")) {
                pool.setMana(1);
                pool.serverTick();
                long wanted = 1 + (lotus.equals("black_lotus") ? 8_000 : 100_000);
                check(drop.getItemStack().getAmount() == 1 && pool.mana() == Math.min(pool.capacity(), wanted), "lotus yield " + id);
            }
            pool.setMana(pool.capacity());
            int remaining = drop.getItemStack().getAmount();
            pool.serverTick();
            check(drop.isValid() && drop.getItemStack().getAmount() == remaining, "full pool consumed lotus");
            drop.remove();
        }
        CraftEngineBlocks.remove(site.getBlock(), false);
    }

    private static void transfers(Block flower) {
        var container = flower.getRelative(1, 0, 0);
        container.setType(Material.BARREL, false);
        var inv = ((Container) container.getState()).getInventory();
        for (int slot = 0; slot < inv.getSize(); slot++) inv.setItem(slot, new ItemStack(Material.DIRT,64));
        inv.setItem(0, new ItemStack(Material.STONE,62));
        var drop = flower.getWorld().dropItem(flower.getLocation().add(.5,.5,.5), new ItemStack(Material.STONE,7));
        var type = FlowerType.byId("spectranthemum");
        check(FunctionalFlowers.run(flower.getWorld(), flower, "teleport", type) == 1 && drop.isValid()
                && drop.getItemStack().getAmount() == 5 && inv.getItem(0).getAmount() == 64, "partial transfer balance");
        check(FunctionalFlowers.run(flower.getWorld(), flower, "teleport", type) == 0 && drop.getItemStack().getAmount() == 5,
                "full container charged mana or changed stack");
        inv.clear(1);
        check(FunctionalFlowers.run(flower.getWorld(), flower, "teleport", type) == 1 && !drop.isValid()
                && inv.getItem(1).getAmount() == 5, "remaining items transferred exactly once");
        inv.clear();
        container.setType(Material.AIR, false);
    }

    private static void check(boolean value, String message) { if (!value) throw new IllegalStateException(message); }
}
