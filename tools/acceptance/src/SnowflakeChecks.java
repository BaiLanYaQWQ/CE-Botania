package acceptance;

import com.google.gson.JsonParser;
import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.BeltAndPendantEffects;
import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.type.Snow;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;

import static acceptance.BeltPendantChecks.menu;

final class SnowflakeChecks {
    static void checkSlotModels(Path root) throws Exception {
        var assets = root.resolve("assets/botania");
        for (String slot : List.of("ring", "belt", "necklace", "head", "face", "body", "charm")) {
            String path = "gui/baubles/" + slot;
            var item = JsonParser.parseString(Files.readString(assets.resolve("items/" + path + ".json"))).getAsJsonObject();
            var model = JsonParser.parseString(Files.readString(assets.resolve("models/" + path + ".json"))).getAsJsonObject();
            check(("botania:" + path).equals(item.getAsJsonObject("model").get("model").getAsString())
                            && ("botania:" + path).equals(model.getAsJsonObject("textures").get("layer0").getAsString()),
                    "generated model chain " + slot);
            java.awt.image.BufferedImage image;
            try (var stream = Files.newInputStream(assets.resolve("textures/" + path + ".png"))) {
                image = ImageIO.read(stream);
            }
            check(image.getWidth() == 16 && image.getHeight() == 16, "icon size " + slot);
            int visible = 0;
            for (int pixel : image.getRGB(0, 0, 16, 16, null, 0, 16)) if ((pixel >>> 24) != 0) visible++;
            check(visible > 0 && visible < 256, "icon outline " + slot);
        }
    }

    static void run(JavaPlugin plugin, World world, Consumer<String> done) {
        Block ice = world.getBlockAt(521, 150, 520);
        ice.getChunk().addPluginChunkTicket(plugin);
        try {
            Player player = TabletChecks.createPlayer(world);
            player.setGameMode(GameMode.SURVIVAL);
            var effects = HandlerList.getRegisteredListeners(Bukkit.getPluginManager().getPlugin("CeBotania")).stream()
                    .map(listener -> listener.getListener()).filter(BeltAndPendantEffects.class::isInstance)
                    .map(BeltAndPendantEffects.class::cast).findFirst().orElseThrow();
            at(player, 518.5, 151, 520.5);
            emptySlots(player);
            player.getInventory().setItem(9, BotaniaItems.create(BaubleEquipment.SNOWFLAKE_PENDANT));
            menu(player, 9);
            Bukkit.dispatchCommand(player, "baubles");
            check(BaubleEquipment.SNOWFLAKE_PENDANT.equals(BotaniaItems.idOf(player.getOpenInventory()
                    .getTopInventory().getItem(7))), "occupied necklace icon");
            player.closeInventory();

            var ground = world.getBlockAt(518, 150, 520);
            ground.setType(Material.STONE, false);
            for (int[] offset : new int[][]{{0,-1,0},{1,0,0},{-1,0,0},{0,0,1},{0,0,-1}})
                ice.getRelative(offset[0], offset[1], offset[2]).setType(Material.GLOWSTONE);
            ice.setType(Material.WATER, false);
            var inside = ground.getRelative(-9, 0, 0);
            var outside = ground.getRelative(-10, 0, 0);
            var covered = ground.getRelative(0, 0, 4);
            var flowing = ground.getRelative(0, 0, 6);
            for (var b : List.of(inside, outside, covered)) b.setType(Material.WATER, false);
            covered.getRelative(0, 1, 0).setType(Material.STONE, false);
            flowing.setBlockData(Bukkit.createBlockData("minecraft:water[level=2]"), false);
            var feet = ground.getRelative(0, 1, 0);
            player.setSneaking(true);
            effects.tick(player);
            check(ice.getType() == Material.WATER && feet.isEmpty(), "sneaking created ice or snow");
            player.setSneaking(false);
            effects.tick(player);
            check(ice.getType() == Material.FROSTED_ICE && inside.getType() == Material.FROSTED_ICE
                    && outside.getType() == Material.WATER && covered.getType() == Material.WATER
                    && flowing.getType() == Material.WATER, "source water, cover, flow or radius");
            check(feet.getBlockData() instanceof Snow snow && snow.getLayers() == 1, "single snow layer");
            var hot = world.getBlockAt(543, 151, 534);
            world.setBiome(hot.getX(), hot.getY(), hot.getZ(), Biome.DESERT);
            hot.getRelative(0,-1,0).setType(Material.STONE, false);
            at(player, 543.5, 151, 534.5);
            effects.tick(player);
            check(hot.getTemperature() >= .9 && hot.isEmpty(), "snow in warm biome");
            at(player, 518.5, 155, 520.5);
            effects.tick(player);
            check(world.getBlockAt(518, 155, 520).isEmpty(), "unsupported snow");

            var powder = ground.getRelative(0, 0, -4);
            powder.setType(Material.POWDER_SNOW, false);
            powder.getRelative(-1, 0, 0).setType(Material.POWDER_SNOW, false);
            at(player, 517.93, 151, 516.5);
            var boots = new ItemStack(Material.DIAMOND_BOOTS);
            player.getInventory().setBoots(boots);
            var channel = connect(player);
            effects.tick(player);
            expectBlockPacket(channel, powder, Material.SNOW_BLOCK);
            player.setSneaking(true);
            effects.tick(player);
            expectBlockPacket(channel, powder, Material.POWDER_SNOW);
            check(crossPowder(player) < 151, "sneaking wearer supported");
            at(player, 517.93, 151, 516.5);
            player.setSneaking(false);
            effects.tick(player);
            expectBlockPacket(channel, powder, Material.SNOW_BLOCK);
            var observer = TabletChecks.createPlayer(world);
            observer.setGameMode(GameMode.SURVIVAL);
            at(observer, 517.93, 151, 516.5);
            connect(observer);
            check(crossPowder(observer) < 151, "unequipped observer supported");
            disconnect(observer);
            check(crossPowder(player) == 151, "wearer sank");
            check(powder.getType() == Material.POWDER_SNOW && boots.equals(player.getInventory().getBoots()),
                    "real powder or boots changed");
            menu(player, 7);
            expectBlockPacket(channel, powder, Material.POWDER_SNOW);
            emptySlots(player);
            check(crossPowder(player) < 151, "removed pendant still supports wearer");
            effects.tick(player);
            disconnect(player);
            check(ice.getType() == Material.FROSTED_ICE, "removal erased temporary ice");
            plugin.getLogger().info("CE_ACCEPT snowflake source_radius=9/10 flowing/covered=water sneak=off cold_snow=1 warm/air=0 powder=wearer_only icons=8");
            new BukkitRunnable() {
                int ticks;
                final LinkedHashSet<Integer> ages = new LinkedHashSet<>();
                @Override public void run() {
                    ticks += 5;
                    if (ice.getBlockData() instanceof Ageable age) ages.add(age.getAge());
                    boolean melted = ice.getType() == Material.WATER;
                    if (!melted && ticks < 900) return;
                    cancel();
                    ice.getChunk().removePluginChunkTicket(plugin);
                    if (melted) plugin.getLogger().info("CE_ACCEPT snowflake natural_melt_ticks=" + ticks + " ages=" + ages);
                    done.accept(melted ? null : "snowflake ice did not melt, ages=" + ages);
                }
            }.runTaskTimer(plugin, 5, 5);
        } catch (Throwable failure) {
            ice.getChunk().removePluginChunkTicket(plugin);
            plugin.getLogger().log(Level.SEVERE, "Snowflake check failed", failure);
            done.accept(failure.toString());
        }
    }

    private static void emptySlots(Player p) {
        Bukkit.dispatchCommand(p, "baubles");
        var top = p.getOpenInventory().getTopInventory();
        var icons = List.of("head", "belt", "face", "ring", "body", "ring", "charm", "necklace");
        for (int i = 0; i < icons.size(); i++) {
            String icon = icons.get(i);
            check(("botania:gui/baubles/" + icon).equals(String.valueOf(top.getItem(i)
                    .getItemMeta().getItemModel())), "menu slot " + i);
        }
        p.closeInventory();
    }

    private static void at(Player p, double x, double y, double z) throws ReflectiveOperationException {
        var handle = p.getClass().getMethod("getHandle").invoke(p);
        handle.getClass().getMethod("setPos", double.class, double.class, double.class).invoke(handle, x, y, z);
        BeltPendantChecks.clientLoaded(handle);
    }

    private static double crossPowder(Player p) throws ReflectiveOperationException {
        var handle = p.getClass().getMethod("getHandle").invoke(p);
        var listener = handle.getClass().getField("connection").get(handle);
        var type = Class.forName("net.minecraft.network.protocol.game.ServerboundMovePlayerPacket");
        var pos = Class.forName(type.getName() + "$Pos").getConstructor(double.class, double.class, double.class,
                boolean.class, boolean.class);
        var end = Class.forName("net.minecraft.network.protocol.game.ServerboundClientTickEndPacket");
        var move = listener.getClass().getMethod("handleMovePlayer", type);
        var endTick = listener.getClass().getMethod("handleClientTickEnd", end);
        double x = p.getX();
        for (double[] target : new double[][] {{x + .075, 151}, {x + .15, 150.92}}) {
            move.invoke(listener, pos.newInstance(target[0], target[1], 516.5, target[1] == 151, false));
            endTick.invoke(listener, end.getField("INSTANCE").get(null));
        }
        check(Math.abs(p.getX() - (x + .15)) < .001, "movement packet ignored, location=" + p.getLocation());
        // A corrected move creates a teleport, which a client acknowledges before moving again.
        var pending = listener.getClass().getDeclaredField("awaitingPositionFromClient");
        pending.setAccessible(true);
        if (pending.get(listener) == null) return p.getY();
        var ack = Class.forName("net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket");
        var sequence = listener.getClass().getDeclaredField("awaitingTeleport");
        sequence.setAccessible(true);
        listener.getClass().getMethod("handleAcceptTeleportPacket", ack)
                .invoke(listener, ack.getConstructor(int.class, double.class, double.class, double.class, float.class, float.class)
                        .newInstance(sequence.getInt(listener), p.getX(), p.getY(), p.getZ(), p.getYaw(), p.getPitch()));
        return p.getY();
    }

    // Collect the same block updates that a vanilla client would receive.
    static Object connect(Player player) throws ReflectiveOperationException {
        var handle = player.getClass().getMethod("getHandle").invoke(player);
        var listener = handle.getClass().getField("connection").get(handle);
        var connection = listener.getClass().getField("connection").get(listener);
        var channel = Class.forName("io.netty.channel.embedded.EmbeddedChannel").getConstructor().newInstance();
        connection.getClass().getField("channel").set(connection, channel);
        var level = player.getWorld().getClass().getMethod("getHandle").invoke(player.getWorld());
        level.getClass().getMethod("addNewPlayer", handle.getClass()).invoke(level, handle);
        return channel;
    }

    static void disconnect(Player player) throws ReflectiveOperationException {
        var handle = player.getClass().getMethod("getHandle").invoke(player);
        var level = player.getWorld().getClass().getMethod("getHandle").invoke(player.getWorld());
        var reason = Class.forName("net.minecraft.world.entity.Entity$RemovalReason");
        level.getClass().getMethod("removePlayerImmediately", handle.getClass(), reason)
                .invoke(level, handle, reason.getField("DISCARDED").get(null));
    }

    private static void expectBlockPacket(Object channel, Block block, Material expected) throws Exception {
        channel.getClass().getMethod("runPendingTasks").invoke(channel);
        var read = channel.getClass().getMethod("readOutbound");
        Object lastState = null;
        for (Object packet; (packet = read.invoke(channel)) != null;) {
            if (!packet.getClass().getSimpleName().equals("ClientboundBlockUpdatePacket")) continue;
            var pos = packet.getClass().getMethod("getPos").invoke(packet);
            if ((int) pos.getClass().getMethod("getX").invoke(pos) != block.getX()
                    || (int) pos.getClass().getMethod("getY").invoke(pos) != block.getY()
                    || (int) pos.getClass().getMethod("getZ").invoke(pos) != block.getZ()) continue;
            lastState = packet.getClass().getMethod("getBlockState").invoke(packet);
        }
        var nativeData = expected.createBlockData();
        check(nativeData.getClass().getMethod("getState").invoke(nativeData).equals(lastState),
                "expected client surface packet " + expected + ", got " + lastState);
    }

    private static void check(boolean condition, String detail) {
        if (!condition) throw new IllegalStateException("Snowflake check: " + detail);
    }
}
