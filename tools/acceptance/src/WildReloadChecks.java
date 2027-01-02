package acceptance;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.block.entity.renderer.constant.ItemDisplayBlockEntityElement;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

final class WildReloadChecks implements Listener {
    private final JavaPlugin plugin;
    private final World world;
    private final Consumer<String> finish;
    private final Map<BlockPos,String> wild = new LinkedHashMap<>();

    WildReloadChecks(JavaPlugin plugin, World world, Consumer<String> finish) {
        this.plugin = plugin;
        this.world = world;
        this.finish = finish;
    }

    private net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer viewer;

    void start() throws ReflectiveOperationException {
        viewer = BreweryChecks.createPlayer(world);
        for (int i = 0; i < 100 && wild.size() < 8; i++) {
            int x = 1024 + i % 10, z = 1024 + i / 10;
            world.getChunkAt(x,z).setForceLoaded(true);
            var chunk = BukkitAdaptor.adapt(world).storageWorld().getChunkAtIfLoaded(x,z);
            if (chunk == null) continue;
            for (var section : chunk.sections()) {
                if (section == null || section.isEmpty()) continue;
                for (int j = 0; j < 4096; j++) {
                    var state = section.getBlockState(j);
                    if (state == null || state.isEmpty()) continue;
                    var id = state.owner().value().id();
                    if (id.namespace().equals("botania") && id.value().endsWith("_mystical_flower"))
                        wild.put(new BlockPos(x*16+(j&15),section.sectionY()*16+(j>>8),z*16+((j>>4)&15)), id.value());
                }
            }
        }
        if (wild.size() < 3) throw new IllegalStateException("普通地形中野花样本不足");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                inspect("重载前");
                // 单独模拟区块仍是花、展示却引用旧装饰方块或丢失的情况。
                var positions = wild.keySet().iterator();
                var wrong = positions.next();
                var missing = positions.next();
                var storage = BukkitAdaptor.adapt(world).storageWorld();
                var chunk = storage.getChunkAtIfLoaded(wrong.x() >> 4, wrong.z() >> 4);
                chunk.removeConstantBlockEntityRenderer(wrong);
                chunk.addConstantBlockEntityRenderer(wrong, CraftEngineBlocks.byId(Key.of("botania:mana_glass")).defaultState());
                storage.getChunkAtIfLoaded(missing.x() >> 4, missing.z() >> 4).removeConstantBlockEntityRenderer(missing);
                var sample = positions.next();
                var normal = (ItemDisplayBlockEntityElement) storage.getChunkAtIfLoaded(sample.x() >> 4, sample.z() >> 4)
                        .getConstantBlockEntityRenderer(sample).elements()[0];
                new org.bukkit.scheduler.BukkitRunnable() {
                    int ticks;
                    @Override public void run() {
                        if (++ticks > 30) { cancel(); return; }
                        try {
                            if (displayItem(normal).getType() == org.bukkit.Material.BARRIER) {
                                plugin.getLogger().info("CE_ACCEPT WILD 重载期间展示物品回退为屏障 tick=" + ticks);
                                cancel();
                            }
                        } catch (ReflectiveOperationException error) { cancel(); finish.accept(error.toString()); }
                    }
                }.runTaskTimer(plugin, 1, 1);
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "ce reload all");
            } catch (Throwable t) { finish.accept(t.toString()); }
        }, 20);
    }

    @EventHandler public void reload(CraftEngineReloadEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try { inspect("重载后"); finish.accept(null); }
            catch (Throwable t) { finish.accept(t.toString()); }
        }, 60);
    }

    private void inspect(String phase) throws ReflectiveOperationException {
        for (var entry : wild.entrySet()) {
            var p = entry.getKey();
            var chunk = BukkitAdaptor.adapt(world).storageWorld().getChunkAtIfLoaded(p.x()>>4,p.z()>>4);
            var state = chunk.getBlockState(p);
            var block = world.getBlockAt(p.x(),p.y(),p.z());
            var real = CraftEngineBlocks.getCustomBlockState(block.getBlockData());
            var renderer = chunk.getConstantBlockEntityRenderer(p);
            var display = renderer == null ? null : (ItemDisplayBlockEntityElement) renderer.elements()[0];
            var expected = Key.of("botania", entry.getValue());
            var item = Key.of("botania", "render/" + entry.getValue());
            if (!expected.equals(state.owner().value().id()) || real == null || !expected.equals(real.owner().value().id())
                    || display == null || !item.equals(display.config.itemId))
                throw new IllegalStateException(phase + p + " 预期=" + item + " 渲染=" + (display == null ? null : display.config.itemId));
            if (!item.equals(CraftEngineItems.getCustomItemId(displayItem(display))))
                throw new IllegalStateException(phase + p + " 展示数据包中的物品不匹配 " + item);
        }
        plugin.getLogger().info("CE_ACCEPT WILD " + phase + " 方块与展示物品一致 数量=" + wild.size());
    }

    private org.bukkit.inventory.ItemStack displayItem(ItemDisplayBlockEntityElement display) throws ReflectiveOperationException {
        for (var data : display.config.metadataValues(viewer, display.tintSource, false)) {
            var value = data.getClass().getMethod("value").invoke(data);
            if (value.getClass().getName().equals("net.minecraft.world.item.ItemStack"))
                return (org.bukkit.inventory.ItemStack) Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack")
                        .getMethod("asBukkitMirror", value.getClass()).invoke(null, value);
        }
        throw new IllegalStateException("缺少展示物品");
    }
}
