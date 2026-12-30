package net.bailanya.cebotania.flower;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.data.Levelled;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Bubbell's temporary dry volume. Only plain water may be displaced. */
public final class BubbleFields implements Listener, Runnable {
    private static final NamespacedKey WATER = new NamespacedKey("cebotania", "bubbell_water");
    private static final Map<Block, Field> fields = new HashMap<>();
    private final Map<Chunk, Map<Block, Integer>> displaced = new HashMap<>();

    private static final class Field {
        int last, radius, ticks;
    }

    public static void maintain(Block block, int limit) {
        var field = fields.computeIfAbsent(block, ignored -> new Field());
        field.last = Bukkit.getCurrentTick();
        if (++field.ticks % 10 == 0 && field.radius < limit) field.radius++;
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        if (fields.isEmpty() || event.getBlock().getType() != Material.WATER) return;
        var target = event.getToBlock();
        var stored = displaced.get(target.getChunk());
        if (stored != null && stored.containsKey(target)) event.setCancelled(true);
    }

    @Override
    public void run() {
        if (fields.isEmpty() && displaced.isEmpty()) return;
        fields.entrySet().removeIf(e -> Bukkit.getCurrentTick() - e.getValue().last > 1);
        Set<Block> active = new HashSet<>();
        Set<Chunk> changed = new HashSet<>();
        fields.forEach((center, field) -> {
            var world = center.getWorld();
            int r = field.radius;
            for (int x = -r + 1; x < r; x++) for (int z = -r + 1; z < r; z++) {
                int span = r*r - x*x - z*z;
                if (span <= 0 || !world.isChunkLoaded((center.getX()+x) >> 4, (center.getZ()+z) >> 4)) continue;
                for (int y = 1-r; y < r; y++) {
                    if (y*y >= span || center.getY()+y < world.getMinHeight() || center.getY()+y >= world.getMaxHeight()) continue;
                    var block = center.getRelative(x, y, z);
                    active.add(block);
                    if (block.getType() != Material.WATER) continue;
                    var chunk = block.getChunk();
                    displaced.computeIfAbsent(chunk, ignored -> new HashMap<>())
                            .putIfAbsent(block, ((Levelled) block.getBlockData()).getLevel());
                    changed.add(chunk);
                    block.setType(Material.AIR, false);
                }
            }
        });
        displaced.forEach((chunk, water) -> water.entrySet().removeIf(entry -> {
            if (active.contains(entry.getKey())) return false;
            restore(entry.getKey(), entry.getValue());
            changed.add(chunk);
            return true;
        }));
        // A chunk saved during a crash can restore its own water without a flower or neighbour.
        for (var chunk : changed) {
            var water = displaced.get(chunk);
            if (water.isEmpty()) {
                chunk.getPersistentDataContainer().remove(WATER);
                displaced.remove(chunk);
            } else {
                int[] data = water.entrySet().stream().mapToInt(e -> {
                    var b = e.getKey();
                    return (b.getY() << 12) | ((b.getX() & 15) << 8) | ((b.getZ() & 15) << 4) | e.getValue();
                }).toArray();
                chunk.getPersistentDataContainer().set(WATER, PersistentDataType.INTEGER_ARRAY, data);
            }
        }
    }

    private static void restore(Block block, int level) {
        if (!block.isEmpty()) return; // The player may have built something in the bubble.
        var water = (Levelled) Material.WATER.createBlockData();
        water.setLevel(level);
        block.setBlockData(water, false);
    }

    public void recover(Chunk chunk) {
        var pdc = chunk.getPersistentDataContainer();
        var saved = pdc.get(WATER, PersistentDataType.INTEGER_ARRAY);
        if (saved == null || displaced.containsKey(chunk)) return;
        for (int entry : saved) {
            restore(chunk.getBlock(entry >> 8 & 15, entry >> 12, entry >> 4 & 15), entry & 15);
        }
        pdc.remove(WATER);
    }

    @EventHandler
    public void onLoad(ChunkLoadEvent event) {
        if (!event.isNewChunk()) recover(event.getChunk());
    }

    @EventHandler
    public void onUnload(ChunkUnloadEvent event) {
        var chunk = event.getChunk();
        displaced.remove(chunk); // The chunk journal stays attached until the next load.
        fields.keySet().removeIf(b -> b.getWorld() == chunk.getWorld()
                && b.getX() >> 4 == chunk.getX() && b.getZ() >> 4 == chunk.getZ());
    }

    public void close() {
        fields.clear();
        run();
    }
}
