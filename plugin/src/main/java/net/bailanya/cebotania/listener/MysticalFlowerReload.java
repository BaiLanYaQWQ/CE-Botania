package net.bailanya.cebotania.listener;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** CE 重载时物品表会短暂为空。恢复后只刷新神秘花的展示，不改区块方块和存档。 */
public final class MysticalFlowerReload implements Listener {
    private final JavaPlugin plugin;
    private BukkitTask pending;

    public MysticalFlowerReload(JavaPlugin plugin) { this.plugin = plugin; }

    private record Site(World world, int x, int z) {}

    @EventHandler(priority = EventPriority.MONITOR)
    public void afterReload(CraftEngineReloadEvent event) {
        if (event.isFirstReload()) return;
        Bukkit.getScheduler().runTask(plugin, this::refresh);
    }

    private void refresh() {
        if (pending != null) pending.cancel();
        Map<Key, ImmutableBlockState> flowers = new HashMap<>();
        for (var color : DyeColor.values()) {
            String name = color.name().toLowerCase(Locale.ROOT) + "_mystical_flower";
            var id = Key.of("botania", name);
            var definition = CraftEngineBlocks.byId(id);
            if (definition != null && definition.defaultState().hasConstantBlockEntityRenderer()
                    && CraftEngineItems.byId(Key.of("botania", "render/" + name)) != null) {
                flowers.put(id, definition.defaultState());
            }
        }
        if (flowers.isEmpty()) return;
        var queue = new ArrayDeque<Site>();
        for (var world : Bukkit.getWorlds()) for (var chunk : world.getLoadedChunks()) {
            queue.add(new Site(world, chunk.getX(), chunk.getZ()));
        }
        pending = new BukkitRunnable() {
            @Override public void run() {
                for (int i = 0; i < 32 && !queue.isEmpty(); i++) {
                    var site = queue.removeFirst();
                    if (!site.world.isChunkLoaded(site.x, site.z)) continue;
                    var storage = BukkitAdaptor.adapt(site.world).storageWorld();
                    var chunk = storage == null ? null : storage.getChunkAtIfLoaded(site.x, site.z);
                    if (chunk != null && !chunk.isEmpty()) refreshChunk(chunk, site, flowers);
                }
                if (queue.isEmpty()) { cancel(); pending = null; }
            }
        }.runTaskTimer(plugin, 1, 1);
    }

    private static void refreshChunk(CEChunk chunk, Site site, Map<Key, ImmutableBlockState> flowers) {
        for (var section : chunk.sections()) {
            if (section == null || section.isEmpty() || !section.statesContainer().hasAny(state ->
                    state != null && !state.isEmpty() && flowers.containsKey(state.owner().value().id()))) continue;
            for (int i = 0; i < 4096; i++) {
                var stored = section.getBlockState(i);
                if (stored == null || stored.isEmpty()) continue;
                var current = flowers.get(stored.owner().value().id());
                if (current == null) continue;
                var pos = new BlockPos(site.x * 16 + (i & 15), section.sectionY() * 16 + (i >> 8),
                        site.z * 16 + ((i >> 4) & 15));
                // 传入旧展示让 CE 复用实体编号、更新可见玩家的物品并同步追踪记录。
                // 即使原配置正确，重载窗口发出去的物品也可能是屏障。
                chunk.addConstantBlockEntityRenderer(pos, current, chunk.getConstantBlockEntityRenderer(pos));
            }
        }
    }
}
