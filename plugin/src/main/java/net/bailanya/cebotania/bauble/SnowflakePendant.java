package net.bailanya.cebotania.bauble;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vehicle;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.util.BoundingBox;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class SnowflakePendant implements Listener {
    private static final int RADIUS = 10; // Botania calls Frost Walker with level 8.
    private static final BlockData WATER = Material.WATER.createBlockData();
    private static final BlockData ICE = Material.FROSTED_ICE.createBlockData();
    private static final BlockData LAYER = Material.SNOW.createBlockData();
    private static final BlockData SNOW = Material.SNOW_BLOCK.createBlockData();
    private final BaubleEquipment equipment;
    private final Map<UUID, Set<Block>> surfaces = new HashMap<>();

    SnowflakePendant(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    void tick(Player player) {
        if (player.isSneaking() || player.getGameMode() == GameMode.SPECTATOR) {
            clear(player);
            return;
        }
        var pos = player.getLocation();
        int y = pos.getBlockY();
        if (y <= pos.getWorld().getMinHeight() || y >= pos.getWorld().getMaxHeight()) {
            clear(player);
            return;
        }
        freezeWater(player, pos);
        for (int x = floor(pos.getX() - .25); x <= floor(pos.getX() + .25); x++) {
            for (int z = floor(pos.getZ() - .25); z <= floor(pos.getZ() + .25); z++) {
                if (!pos.getWorld().isChunkLoaded(x >> 4, z >> 4)) continue;
                Block feet = pos.getWorld().getBlockAt(x, y, z);
                if (feet.isEmpty() && feet.canPlace(LAYER) && feet.getTemperature() < .9) form(player, feet, LAYER);
            }
        }
        updateSurface(player, pos);
        if (ThreadLocalRandom.current().nextInt(4) != 0) {
            player.getWorld().spawnParticle(Particle.FALLING_DUST, pos.getX(), pos.getY() + 1.1, pos.getZ(),
                    1, .18, 0, .18, 0, SNOW);
        }
    }

    private static void freezeWater(Player player, Location pos) {
        World world = pos.getWorld();
        int y = pos.getBlockY() - 1;
        int minX = pos.getBlockX() - RADIUS, maxX = pos.getBlockX() + RADIUS;
        int minZ = pos.getBlockZ() - RADIUS, maxZ = pos.getBlockZ() + RADIUS;
        double dy = y + .5 - pos.getY();
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                if (!world.isChunkLoaded(cx, cz) || !world.getChunkAt(cx, cz).contains(WATER)) continue;
                for (int x = Math.max(minX, cx * 16); x <= Math.min(maxX, cx * 16 + 15); x++) {
                    double dx = x + .5 - pos.getX();
                    for (int z = Math.max(minZ, cz * 16); z <= Math.min(maxZ, cz * 16 + 15); z++) {
                        double dz = z + .5 - pos.getZ();
                        if (dx * dx + dy * dy + dz * dz >= RADIUS * RADIUS) continue;
                        var block = world.getBlockAt(x, y, z);
                        if (block.getType() != Material.WATER || !block.getBlockData().equals(WATER)
                                || !block.getRelative(0, 1, 0).isEmpty()) continue;
                        var box = new BoundingBox(x, y, z, x + 1, y + 1, z + 1);
                        if (world.getNearbyEntities(box, e -> e instanceof Vehicle
                                || e instanceof LivingEntity l && l.isCollidable() && !l.isDead()
                                && !(l instanceof Player p && p.getGameMode() == GameMode.SPECTATOR)).isEmpty()) {
                            form(player, block, ICE);
                        }
                    }
                }
            }
        }
    }

    private static void form(Player player, Block block, BlockData data) {
        var state = block.getState();
        state.setBlockData(data);
        if (new EntityBlockFormEvent(player, block, state).callEvent()) state.update(true, true);
    }

    // Vanilla clients use the boots item type for powder-snow collision. Supply a solid
    // snowy surface only to the wearer. The move listener covers crossings before the client sees it.
    private void updateSurface(Player player, Location pos) {
        Set<Block> next = new HashSet<>();
        World world = pos.getWorld();
        int top = floor(pos.getY() + 1e-6) - 1;
        if (!player.isFlying() && !player.isInsideVehicle() && player.getFallDistance() <= 2.5) {
            for (int x = pos.getBlockX() - 2; x <= pos.getBlockX() + 2; x++) {
                for (int z = pos.getBlockZ() - 2; z <= pos.getBlockZ() + 2; z++) {
                    if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
                    var block = world.getBlockAt(x, top, z);
                    if (block.getType() == Material.POWDER_SNOW) next.add(block);
                }
            }
        }
        var previous = surfaces.getOrDefault(player.getUniqueId(), Set.of());
        for (Block b : previous) if (!next.contains(b)) restore(player, b);
        for (Block b : next) if (!previous.contains(b)) player.sendBlockChange(b.getLocation(), SNOW);
        if (next.isEmpty()) surfaces.remove(player.getUniqueId());
        else surfaces.put(player.getUniqueId(), next);
    }

    private static void restore(Player player, Block block) {
        if (block.getWorld() == player.getWorld() && block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)) {
            player.sendBlockChange(block.getLocation(), block.getBlockData());
        }
    }

    public void clear(Player player) {
        var previous = surfaces.remove(player.getUniqueId());
        if (previous != null) previous.forEach(block -> restore(player, block));
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        var from = event.getFrom();
        var to = event.getTo();
        var player = event.getPlayer();
        if (from.getWorld() != to.getWorld() || to.getY() >= from.getY() || player.isSneaking() || player.isFlying()
                || player.isInsideVehicle() || player.getGameMode() == GameMode.SPECTATOR || player.getFallDistance() > 2.5) return;
        int surface = floor(from.getY() + 1e-6);
        if (to.getY() >= surface || surface < from.getWorld().getMinHeight() + 1
                || surface > from.getWorld().getMaxHeight()
                || !BaubleEquipment.SNOWFLAKE_PENDANT.equals(equipment.equippedId(player, BaubleSlot.NECKLACE.ordinal()))) return;
        double half = player.getWidth() / 2 - 1e-6;
        for (int x = floor(to.getX() - half); x <= floor(to.getX() + half); x++) {
            for (int z = floor(to.getZ() - half); z <= floor(to.getZ() + half); z++) {
                if (!to.getWorld().isChunkLoaded(x >> 4, z >> 4)) continue;
                Block block = to.getWorld().getBlockAt(x, surface - 1, z);
                if (block.getType() == Material.POWDER_SNOW) {
                    surfaces.computeIfAbsent(player.getUniqueId(), key -> new HashSet<>()).add(block);
                    player.sendBlockChange(block.getLocation(), SNOW);
                    var supported = to.clone();
                    supported.setY(surface);
                    event.setTo(supported);
                    return;
                }
            }
        }
    }

    private static int floor(double coordinate) { return (int) Math.floor(coordinate); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        if (event.isSneaking()) clear(event.getPlayer());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) { surfaces.remove(event.getPlayer().getUniqueId()); }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) { surfaces.remove(event.getPlayer().getUniqueId()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) { clear(event.getEntity()); }
}
