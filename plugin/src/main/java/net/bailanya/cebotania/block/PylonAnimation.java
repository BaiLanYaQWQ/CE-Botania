package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockPlaceEvent;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Refresh player edits directly and discover existing pylons through the renderer index. */
public final class PylonAnimation implements Runnable, Listener {
    private final Plugin plugin;
    private final Map<Location, Parts> visible = new HashMap<>();
    private int step;

    public PylonAnimation(Plugin plugin) {
        this.plugin = plugin;
    }

    private record Parts(String id, ItemDisplay ring, ItemDisplay crystal, int offset) {
        void remove() { ring.remove(); crystal.remove(); }

        void animate(long gameTime) {
            long time = gameTime + offset;
            // The BER flips model Y/Z before applying its local Y rotations.
            pose(ring, -1.5 * (time % 240), 0);
            pose(crystal, time % 360, -Math.sin(time / 20.0) / 17.5);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(CustomBlockPlaceEvent event) {
        refreshAfterEdit(event.bukkitBlock(), event.blockState());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        refreshAfterEdit(event.getBlock(), CraftEngineBlocks.getCustomBlockState(event.getBlock()));
    }

    private void refreshAfterEdit(Block block, ImmutableBlockState state) {
        if (pylonId(state) == null) return;
        // CraftEngine and Bukkit can still finish or roll back the edit after the event.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)) return;
            var at = block.getLocation().toCenterLocation();
            var id = pylonId(CraftEngineBlocks.getCustomBlockState(block));
            if (id == null) {
                var parts = visible.remove(at);
                if (parts != null) parts.remove();
            } else {
                ensureParts(at, id);
            }
        });
    }

    @Override
    public void run() {
        // Spread CE index reads over a second; shared chunks are scanned once.
        Set<Chunk> chunks = new HashSet<>();
        for (var player : Bukkit.getOnlinePlayers()) chunks.addAll(player.getSentChunks());
        Set<Location> found = new HashSet<>();
        int phase = step++ % 5;
        for (var chunk : chunks) {
            if (phase(chunk.getX(), chunk.getZ()) != phase || !chunk.isLoaded()) continue;
            var world = chunk.getWorld();
            var storage = BukkitAdaptor.adapt(world).storageWorld();
            var stored = storage == null ? null : storage.getChunkAtIfLoaded(chunk.getX(), chunk.getZ());
            if (stored == null) continue;
            for (var pos : stored.constantBlockEntityRendererPositions()) {
                var id = pylonId(stored.getBlockState(pos));
                if (id == null) continue;
                var at = new Location(world, pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5);
                found.add(at);
                ensureParts(at, id);
            }
        }
        visible.entrySet().removeIf(entry -> {
            var at = entry.getKey();
            var p = entry.getValue();
            if (phase(at.getBlockX() >> 4, at.getBlockZ() >> 4) == phase && !found.contains(at)) {
                p.remove();
                return true;
            }
            p.animate(at.getWorld().getGameTime());
            return false;
        });
    }

    private static String pylonId(ImmutableBlockState state) {
        if (state == null || state.isEmpty()) return null;
        var key = state.owner().value().id();
        if (!key.namespace().equals("botania")) return null;
        return switch (key.value()) {
            case "mana_pylon", "natura_pylon", "gaia_pylon" -> key.value();
            default -> null;
        };
    }

    private void ensureParts(Location at, String id) {
        var parts = visible.get(at);
        if (parts != null && id.equals(parts.id) && parts.ring.isValid() && parts.crystal.isValid()) return;
        if (parts != null) parts.remove();
        int hash = (at.getBlockY() + at.getBlockZ() * 31) * 31 + at.getBlockX();
        var replacement = new Parts(id, spawn(at, id + "_ring"), spawn(at, id + "_crystal"),
                new Random(hash).nextInt(360));
        replacement.animate(at.getWorld().getGameTime());
        visible.put(at, replacement);
    }

    private static int phase(int x, int z) { return Math.floorMod(31*x + z, 5); }

    private static ItemDisplay spawn(Location at, String part) {
        var item = BotaniaItems.create("botania:render/" + part);
        return at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setItemStack(item);
            d.setInterpolationDuration(4);
        });
    }

    private static void pose(ItemDisplay display, double degrees, double y) {
        display.setTransformation(new Transformation(new Vector3f(0,(float)y,0),
                new Quaternionf().rotateY((float)Math.toRadians(degrees + 180)),
                new Vector3f(1), new Quaternionf()));
        display.setInterpolationDelay(0);
    }

    public void close() { visible.values().forEach(Parts::remove); visible.clear(); }
}
