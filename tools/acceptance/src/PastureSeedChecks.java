package acceptance;

import net.bailanya.cebotania.block.FlowerController;
import net.bailanya.cebotania.block.PureDaisyController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.function.Consumer;

final class PastureSeedChecks {
    static void run(JavaPlugin probe, World world, Runnable next, Consumer<String> fail)
            throws ReflectiveOperationException {
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.SURVIVAL);
        String[] seeds = {"grass", "podzol", "mycelium", "dry", "golden", "vivid", "scorched", "infused", "mutated"};
        Material[] vanilla = {Material.GRASS_BLOCK, Material.PODZOL, Material.MYCELIUM};
        int y = world.getMaxHeight() - 16;
        for (int i = 0; i < seeds.length; i++) {
            var soil = world.getBlockAt(1000 + i * 16, y, 1000);
            soil.getChunk().load();
            soil.setType(Material.DIRT);
            hold(player, EquipmentSlot.HAND, seeds[i] + "_seeds");
            TabletChecks.clickAsPlayer(player, new BlockPos(soil.getX(), y, soil.getZ()));
            if (i < vanilla.length) {
                check(soil.getType() == vanilla[i], "seed target " + seeds[i]);
            } else {
                check(custom(soil, seeds[i] + "_grass"), "seed target " + seeds[i]);
            }
            check(player.getInventory().getItemInMainHand().getAmount() == 1, "seed consumption " + seeds[i]);
        }

        checkDispenser(world.getBlockAt(1160, y, 1000));
        var soil = world.getBlockAt(1000, y, 1016);
        soil.getChunk().load();
        hold(player, EquipmentSlot.OFF_HAND, "overgrowth_seed");
        soil.setType(Material.DIRT);
        interact(player, soil, EquipmentSlot.OFF_HAND, false);
        check(soil.getType() == Material.DIRT && amount(player, EquipmentSlot.OFF_HAND) == 2, "overgrowth on dirt");
        soil.setType(Material.GRASS_BLOCK);
        interact(player, soil, EquipmentSlot.OFF_HAND, true);
        check(soil.getType() == Material.GRASS_BLOCK && amount(player, EquipmentSlot.OFF_HAND) == 2, "denied seed");
        interact(player, soil, EquipmentSlot.OFF_HAND, false);
        check(custom(soil, "enchanted_soil") && amount(player, EquipmentSlot.OFF_HAND) == 1, "overgrowth off hand");
        checkFlowers(soil);
        var decorativeSoil = world.getBlockAt(1048, y, 1000);
        checkFlowersOn(decorativeSoil, "pure_daisy", 1);
        var coveredByWater = world.getBlockAt(1008, y, 1017);
        coveredByWater.setType(Material.DIRT);
        coveredByWater.getRelative(BlockFace.UP).setType(Material.WATER, false);
        var dirt = soil.getRelative(BlockFace.SOUTH);
        dirt.setType(Material.GRASS_BLOCK);

        var origin = world.getBlockAt(1008, y, 1016);
        origin.setType(Material.DIRT);
        var neighbor = origin.getRelative(BlockFace.EAST);
        neighbor.setType(Material.DIRT);
        var covered = origin.getRelative(BlockFace.WEST);
        covered.setType(Material.DIRT);
        covered.getRelative(BlockFace.UP).setType(Material.STONE);
        player.setGameMode(GameMode.CREATIVE);
        hold(player, EquipmentSlot.HAND, "podzol_seeds");
        interact(player, origin, EquipmentSlot.HAND, false);
        interact(player, origin, EquipmentSlot.HAND, false);
        check(origin.getType() == Material.PODZOL && amount(player, EquipmentSlot.HAND) == 2, "creative seed");
        check(neighbor.getType() == Material.DIRT, "seed spread immediately");
        Bukkit.getScheduler().runTaskLater(probe, () -> {
            try {
                check(neighbor.getType() == Material.PODZOL, "seed did not spread on first pulse");
                check(covered.getType() == Material.DIRT, "seed spread under stone");
                check(coveredByWater.getType() == Material.DIRT, "seed spread underwater");
                check(dirt.getType() == Material.GRASS_BLOCK, "overgrowth seed spread");
                afterSpread(probe, origin, next, fail);
            } catch (Exception failure) {
                fail.accept(failure.toString());
            }
        }, 21L);
    }

    private static void checkDispenser(Block block) {
        block.getChunk().load();
        block.setType(Material.DISPENSER, false);
        var facing = (Directional) block.getBlockData();
        facing.setFacing(BlockFace.UP);
        block.setBlockData(facing, false);
        var inventory = ((Dispenser) block.getState()).getInventory();
        var target = block.getRelative(BlockFace.UP);
        target.setType(Material.DIRT, false);
        inventory.setItem(6, BotaniaItems.create("botania:dry_seeds", 3));
        check(((Dispenser) block.getState()).dispense() && custom(target, "dry_grass"), "dispenser did not sow");
        check(inventory.getItem(6).getAmount() == 2, "dispenser did not consume exactly one seed");
        target.setType(Material.AIR, false);
        check(((Dispenser) block.getState()).dispense(), "dispenser failed to eject seed");
        check(inventory.getItem(6).getAmount() == 1 && block.getWorld().getNearbyEntitiesByType(Item.class,
                target.getLocation().toCenterLocation(), 2, item ->
                        BotaniaItems.idOf(item.getItemStack()).equals("botania:dry_seeds")).size() == 1,
                "dispenser did not fall back to ejecting seed");
    }

    private static void afterSpread(JavaPlugin probe, Block origin, Runnable next, Consumer<String> fail) {
        Bukkit.getScheduler().runTaskLater(probe, () -> {
            var late = origin.getRelative(BlockFace.NORTH);
            late.setType(Material.DIRT, false);
            Bukkit.getScheduler().runTaskLater(probe, () -> {
                try {
                    check(late.getType() == Material.DIRT, "seed still spread after 80 ticks");
                    probe.getLogger().info("CE_ACCEPT PASTURE_SEEDS variants=10 survival=consumed creative=retained"
                            + " off_hand=true dispenser=consumed,emitted denied=unchanged first_tick=20 stopped_after=80 covered=unchanged"
                            + " enchanted_soil=double_tick,thermalily,pure_daisy");
                    next.run();
                } catch (Exception failure) {
                    fail.accept(failure.toString());
                }
            }, 22L);
        }, 60L);
    }

    private static void checkFlowers(Block soil) {
        checkFlowersOn(soil, "thermalily", 2);
        checkFlowersOn(soil, "pure_daisy", 2);
    }

    private static void checkFlowersOn(Block soil, String id, int expectedTicks) {
        var flower = soil.getRelative(BlockFace.UP);
        check(CraftEngineBlocks.place(flower.getLocation(), Key.of("botania", id), true), "flower on " + soil + ": " + id);
        var pos = new BlockPos(flower.getX(), flower.getY(), flower.getZ());
        var entity = BukkitAdaptor.adapt(soil.getWorld()).storageWorld().getBlockEntityAtIfLoaded(pos);
        check(entity != null, "missing flower controller for " + id);
        if (id.endsWith("pure_daisy")) {
            var daisy = entity.controller.get(PureDaisyController.class, 0);
            int before = daisy.ticks();
            daisy.serverTick();
            check(daisy.ticks() == before + expectedTicks, "enchanted soil daisy tick count for " + id);
        } else {
            var controller = entity.controller.get(FlowerController.class, 0);
            int before = controller.ticks();
            controller.serverTick();
            check(controller.ticks() == before + expectedTicks, "enchanted soil tick count for " + id);
        }
        CraftEngineBlocks.remove(flower);
    }

    private static boolean custom(Block block, String id) {
        var state = CraftEngineBlocks.getCustomBlockState(block);
        return state != null && !state.isEmpty() && state.owner().value().id().equals(Key.of("botania", id));
    }

    private static void hold(Player player, EquipmentSlot hand, String id) {
        player.getInventory().setItem(hand, BotaniaItems.create("botania:" + id, 2));
    }

    private static int amount(Player player, EquipmentSlot hand) {
        return player.getInventory().getItem(hand).getAmount();
    }

    private static void interact(Player player, Block soil, EquipmentSlot hand, boolean denied) {
        var event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, player.getInventory().getItem(hand),
                soil, BlockFace.UP, hand);
        if (denied) event.setUseInteractedBlock(Event.Result.DENY);
        event.callEvent();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
