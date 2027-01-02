package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorTemplate;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/** 保留 1.0.9 家具的读取入口，原有方块存档则直接由新控制器读取。 */
public final class LegacyFurniture {
    private LegacyFurniture() {}

    static void register(Key key) {
        FurnitureBehaviors.register(key, (definition, config) -> new FurnitureBehaviorTemplate(definition) {
            @Override public FurnitureController createController(Furniture furniture) { return new Data(furniture); }
        });
    }

    private static final class Data extends FurnitureController {
        private final String name;
        private CompoundTag saved;

        Data(Furniture furniture) {
            super(furniture);
            name = SpreaderController.isSpreader(furniture.id()) ? "cebotania:spreader" : "cebotania:apothecary";
        }

        @Override public void loadCustomData(CompoundTag root) { saved = root.getCompound(name); }
        @Override public void saveCustomData(CompoundTag root) {
            if (saved != null) root.put(name, saved);
        }

        @Override public void onLoad() {
            // 等 CE 完成家具登记和区块恢复。跨区块墙挂家具不强制加载相邻区块。
            var plugin = JavaPlugin.getProvidingPlugin(LegacyFurniture.class);
            var anchor = ((BukkitFurniture) furniture).baseEntity();
            Bukkit.getScheduler().runTask(plugin, () -> restore(plugin, anchor));
        }

        private void restore(JavaPlugin plugin, org.bukkit.entity.Entity anchor) {
            var old = (BukkitFurniture) furniture;
            // CE 的实体包装器只存弱引用。排队期间家具可能已被拆除、迁移或重新加载。
            if (!anchor.isValid() || CraftEngineFurniture.getLoadedFurnitureByMetaEntity(anchor) != old) return;
            var target = target(old);
            if (target != null && !target.isWorldLoaded()) return;
            if (target != null && !target.getWorld().isChunkLoaded(target.getBlockX() >> 4, target.getBlockZ() >> 4)) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> restore(plugin, anchor), 100L);
            } else if (!migrate(old)) {
                plugin.getLogger().warning("保留未能迁移的旧家具 " + old.id() + " " + old.location());
            }
        }
    }

    private static org.bukkit.Location target(BukkitFurniture old) {
        if (old.hitboxes().isEmpty()) return null;
        // 墙面和天花板的锚点可能不在设备所在格，沿用原发射器的命中框中心。
        var box = old.hitboxes().getFirst().part(0).aabb();
        return new org.bukkit.Location(old.location().getWorld(), (box.minX + box.maxX) / 2,
                (box.minY + box.maxY) / 2, (box.minZ + box.maxZ) / 2);
    }

    public static boolean migrate(BukkitFurniture old) {
        if (!old.isValid() || !old.baseEntity().isValid()) return false;
        var id = old.id();
        boolean spreader = SpreaderController.isSpreader(id);
        if (!spreader && !ApothecaryController.ID.equals(id)) return false;
        var data = old.controller.get(Data.class, 0);
        if (data == null) return false;
        var target = target(old);
        if (target == null || !target.isWorldLoaded()) return false;
        int x = target.getBlockX(), y = target.getBlockY(), z = target.getBlockZ();
        var world = target.getWorld();
        if (y < world.getMinHeight() || y >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) return false;
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        var block = world.getBlockAt(x, y, z);
        if (storage == null || storage.getChunkAtIfLoaded(x >> 4, z >> 4) == null || !block.isEmpty()) return false;
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state != null && !state.isEmpty()) return false;
        var root = new CompoundTag();
        data.saveCustomData(root);
        if (!CraftEngineBlocks.place(block.getLocation(), id, false)) return false;
        boolean migrated = false;
        ApothecaryController table = null;
        try {
            var pos = new BlockPos(x, y, z);
            var entity = storage.getBlockEntityAtIfLoaded(pos);
            if (entity == null) return false;
            if (spreader) {
                var device = entity.controller.get(SpreaderController.class, 0);
                if (device == null) return false;
                device.loadCustomData(root);
            } else {
                table = entity.controller.get(ApothecaryController.class, 0);
                if (table == null) return false;
                table.water("water".equals(old.currentVariant().name()));
                table.loadCustomData(root);
            }
            storage.blockEntityChanged(pos);
            FurnitureSnapshots.hideCurrent(old);
            CraftEngineFurniture.remove(old, false, false);
            migrated = !old.isValid();
            return migrated;
        } finally {
            if (!migrated && old.isValid()) {
                // 回滚时材料仍在旧家具内，不能由方块再次掉落。
                if (table != null) table.water(false);
                CraftEngineBlocks.remove(block, false);
            }
        }
    }
}
