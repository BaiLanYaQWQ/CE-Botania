package acceptance;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.core.world.BlockHitResult;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

final class PylonChecks {
    static void run(JavaPlugin probe, World world, Runnable next, Consumer<String> fail)
            throws ReflectiveOperationException {
        var player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.CREATIVE);
        var cePlayer = BukkitAdaptor.adapt(player);
        if (cePlayer == null) {
            var channel = Class.forName("io.netty.channel.Channel", false, BukkitServerPlayer.class.getClassLoader());
            cePlayer = BukkitServerPlayer.class.getConstructor(BukkitCraftEngine.class, channel)
                    .newInstance(BukkitCraftEngine.instance(), null);
            cePlayer.setPlayer(player);
        }
        var placed = new ArrayList<Block>();
        var ids = new String[]{"mana_pylon", "natura_pylon", "gaia_pylon"};
        int y = world.getMaxHeight() - 18;
        for (int i = 0; i < ids.length; i++) {
            var base = world.getBlockAt(560 + i * 16, y, 529);
            base.getChunk().load();
            base.setType(Material.STONE, false);
            var block = base.getRelative(BlockFace.UP);
            placed.add(block);
            var definition = CraftEngineItems.byId("botania:" + ids[i]);
            player.getInventory().setItemInMainHand(definition.buildBukkitItem());
            var hit = new BlockHitResult(new Vec3d(base.getX() + 0.5, y + 1.0, base.getZ() + 0.5),
                    Direction.UP, new BlockPos(base.getX(), y, base.getZ()), false);
            var context = new UseOnContext(BukkitAdaptor.adapt(world), cePlayer, InteractionHand.MAIN_HAND,
                    BukkitAdaptor.adapt(player.getInventory().getItemInMainHand()), hit);
            require(definition.behavior().useOnBlock(context).success(), "could not place " + ids[i]);
        }

        Bukkit.getScheduler().runTask(probe, () -> {
            try {
                player.getInventory().setItemInMainHand(null);
                for (int i = 0; i < ids.length; i++) {
                    var block = placed.get(i);
                    var prefix = "botania:render/" + ids[i];
                    require(parts(block).equals(Set.of(prefix + "_ring", prefix + "_crystal")),
                            "missing pylon model one tick after placing " + ids[i]);
                    require(player.breakBlock(block) && !CraftEngineBlocks.isCustomBlock(block),
                            "could not break " + ids[i]);
                }
            } catch (Exception failure) {
                fail.accept(failure.toString());
                return;
            }
            Bukkit.getScheduler().runTask(probe, () -> {
                try {
                    for (var block : placed) {
                        require(parts(block).isEmpty(), "pylon model remained one tick after breaking " + block);
                        block.getRelative(BlockFace.DOWN).setType(Material.AIR, false);
                    }
                    probe.getLogger().info("CE_ACCEPT PYLONS variants=3 place_model_ticks=1 break_model_ticks=1");
                    next.run();
                } catch (Exception failure) {
                    fail.accept(failure.toString());
                }
            });
        });
    }

    private static Set<String> parts(Block block) {
        return block.getWorld().getNearbyEntitiesByType(ItemDisplay.class, block.getLocation().toCenterLocation(), 0.3)
                .stream().map(ItemDisplay::getItemStack).map(BotaniaItems::idOf)
                .collect(Collectors.toSet());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
