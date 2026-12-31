package net.bailanya.cebotania.core;

import net.bailanya.cebotania.block.ManaBlockController;
import net.bailanya.cebotania.block.MachineController;
import net.bailanya.cebotania.block.FlowerController;
import net.bailanya.cebotania.block.CellController;
import net.bailanya.cebotania.block.ApothecaryController;
import net.bailanya.cebotania.block.ManaBursts;
import net.bailanya.cebotania.block.SpreaderController;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.bailanya.cebotania.flower.SolegnoliaIndex;
import net.bailanya.cebotania.block.ManaPoolController;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 自己管的刻调度：登记所有"活着"的方块实体，由一个 Bukkit 任务每刻推一遍。
 *
 * <p>为什么不用 CraftEngine 的 {@code createBlockEntityTicker}：实测它的 ticker
 * 只被调用一次就再也没来过（用透明载体 + 实体渲染的方块上尤其明显），而机器、
 * 花这类东西必须长期逐刻跑。这里的做法和 ce-mekanism 一致 —— 控制器自己在
 * onLoad/onUnload 里登记注销，调度器只负责按刻遍历。</p>
 *
 * <p>线程约定：所有 tick 都在主线程跑，注册表用并发集合只是为了在区块异步
 * 卸载时不至于抛 ConcurrentModificationException。</p>
 */
public final class TickBus {

    private final JavaPlugin plugin;
    private final Set<ManaBlockController> controllers = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<CEWorld, ConcurrentHashMap<BlockPos, SpreaderController>> spreaders = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Block, ApothecaryController> apothecaries = new ConcurrentHashMap<>();
    private final Set<CellController> pendingCells = ConcurrentHashMap.newKeySet();
    public void scheduleCell(CellController cell) { pendingCells.add(cell); }

    private final ManaBursts bursts = new ManaBursts();
    private final net.bailanya.cebotania.block.AvatarEffects avatarEffects = new net.bailanya.cebotania.block.AvatarEffects();
    public net.bailanya.cebotania.block.AvatarEffects avatarEffects() { return avatarEffects; }
    private final Set<ManaPoolController> pools = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<Object, Block> bergamutes = new ConcurrentHashMap<>();
    private final SolegnoliaIndex solegnolias = new SolegnoliaIndex();
    private int taskId = -1;

    public TickBus(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void register(ManaBlockController controller) {
        this.controllers.add(controller);
        if (controller instanceof ManaPoolController pool) pools.add(pool);
    }

    public void unregister(ManaBlockController controller) {
        synchronized (this.solegnolias) {
            this.controllers.remove(controller);
            if (controller instanceof MachineController machine) machine.clearBody();
            if (controller instanceof FlowerController flower) flower.clearParticles();
            if (controller instanceof ManaPoolController pool) pools.remove(pool);
            this.solegnolias.remove(controller);
            bergamutes.remove(controller);
        }
    }

    public void bergamute(Object source, Block block) {
        if (block == null) bergamutes.remove(source);
        else bergamutes.putIfAbsent(source, block);
    }

    // Resolve redstone once per pulse, not once for every harvestable block.
    public java.util.List<Location> activeBergamutes(Block drum) {
        return bergamutes.values().stream().filter(b -> b.getWorld() == drum.getWorld()
                && Math.abs(b.getX() - drum.getX()) <= 17 && Math.abs(b.getZ() - drum.getZ()) <= 17
                && b.getWorld().isChunkLoaded(b.getX() >> 4, b.getZ() >> 4) && b.getBlockPower() == 0)
                .map(b -> b.getLocation().toCenterLocation()).toList();
    }

    public void updateSolegnolia(ManaBlockController controller, Block block, int range) {
        synchronized (this.solegnolias) {
            if (range > 0 && this.controllers.contains(controller)) {
                this.solegnolias.activate(controller, block, range);
            } else {
                this.solegnolias.remove(controller);
            }
        }
    }

    public void updateFloatingSolegnolia(java.util.UUID id, Block block, int range) {
        synchronized (solegnolias) {
            if (range > 0) solegnolias.activate(id, block, range);
            else solegnolias.remove(id);
        }
    }

    /** Only visit loaded pools. A per-tick flower used to allocate 2,023 probe positions per scan. */
    public ManaPoolController flowerPool(Block flower, long cost) {
        var world = net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(flower.getWorld()).storageWorld();
        if (world == null) return null;
        ManaPoolController best = null;
        int closest = Integer.MAX_VALUE;
        for (var pool : pools) {
            if (pool.world() != world || pool.mana() < cost) continue;
            var pos = pool.position();
            if (pos == null) continue;
            int x = pos.x() - flower.getX(), y = pos.y() - flower.getY(), z = pos.z() - flower.getZ();
            if (Math.abs(x) > 8 || Math.abs(y) > 3 || Math.abs(z) > 8) continue;
            int distance = x*x + y*y + z*z;
            if (distance > closest || world.getBlockEntityAtIfLoaded(pos) != pool.blockEntity()) continue;
            if (distance == closest && best != null) {
                var prev = best.position();
                if (pos.x() > prev.x() || pos.x() == prev.x() && (pos.y() > prev.y()
                        || pos.y() == prev.y() && pos.z() >= prev.z())) continue;
            }
            closest = distance;
            best = pool;
        }
        return best;
    }

    public boolean suppressesMagnets(Location location) {
        synchronized (this.solegnolias) {
            return this.solegnolias.suppresses(location);
        }
    }

    public ManaBursts bursts() {
        return bursts;
    }

    public void register(Block block, ApothecaryController table) { apothecaries.put(block, table); }
    public void unregister(Block block, ApothecaryController table) { apothecaries.remove(block, table); }
    public ApothecaryController apothecary(Block block) { return apothecaries.get(block); }

    public void register(SpreaderController device) {
        spreaders.computeIfAbsent(device.storage(), ignored -> new ConcurrentHashMap<>()).put(device.position(), device);
    }

    public void unregister(SpreaderController device) {
        var loaded = spreaders.get(device.storage());
        if (loaded == null) return;
        loaded.remove(device.position(), device);
        if (loaded.isEmpty()) spreaders.remove(device.storage(), loaded);
    }

    public SpreaderController spreader(CEWorld world, BlockPos pos) {
        var loaded = spreaders.get(world);
        return loaded == null ? null : loaded.get(pos);
    }

    public int size() {
        return this.controllers.size();
    }

    /** 按世界 + 坐标找已登记的控制器（自检和调试用）。 */
    public <T extends ManaBlockController> T find(org.bukkit.World world, int x, int y, int z,
                                                  Class<T> type) {
        if (world == null) {
            return null;
        }
        for (ManaBlockController controller : this.controllers) {
            var entity = controller.blockEntity();
            if (entity == null || entity.world == null) {
                continue;
            }
            org.bukkit.World controllerWorld =
                    net.bailanya.cebotania.platform.Platform.bukkit(entity.world);
            if (controllerWorld == null || !controllerWorld.equals(world)) {
                continue;
            }
            if (entity.pos.x() == x && entity.pos.y() == y && entity.pos.z() == z
                    && type.isInstance(controller)) {
                return type.cast(controller);
            }
        }
        return null;
    }

    public void start() {
        if (this.taskId != -1) {
            return;
        }
        this.taskId = Bukkit.getScheduler()
                .runTaskTimer(this.plugin, this::pump, 1L, 1L)
                .getTaskId();
    }

    public void stop() {
        if (this.taskId != -1) {
            Bukkit.getScheduler().cancelTask(this.taskId);
            this.taskId = -1;
        }
        synchronized (this.solegnolias) {
            this.bursts.clear();
            avatarEffects.clear();
            spreaders.values().forEach(group -> group.values().forEach(SpreaderController::clearModel));
            spreaders.clear();
            apothecaries.clear();
            pendingCells.clear();
            for (var controller : controllers) {
                if (controller instanceof MachineController machine) machine.clearBody();
                if (controller instanceof FlowerController flower) flower.clearParticles();
            }
            this.controllers.clear();
            bergamutes.clear();
            pools.clear();
            this.solegnolias.clear();
        }
    }

    private void pump() {
        for (var cell : pendingCells) {
            try {
                if (cell.applyPending()) pendingCells.remove(cell);
            } catch (RuntimeException failure) {
                pendingCells.remove(cell);
                plugin.getLogger().log(java.util.logging.Level.WARNING, "细胞方块结算失败", failure);
            }
        }
        try {
            avatarEffects.tick();
        } catch (RuntimeException failure) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "活木化身效果更新失败", failure);
        }
        // CE changed its furniture ticker interface between 26.9 and 26.12.
        // Both versions supply the same onLoad/onUnload hooks for our main-thread scheduler.
        for (var table : apothecaries.values()) {
            try {
                table.serverTick();
            } catch (RuntimeException failure) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "花药台 tick 失败", failure);
                table.onUnload();
            }
        }
        for (var loaded : spreaders.values()) {
            for (var spreader : loaded.values()) {
                try {
                    spreader.serverTick();
                } catch (RuntimeException failure) {
                    plugin.getLogger().log(java.util.logging.Level.WARNING, "发射器家具 tick 失败", failure);
                    unregister(spreader);
                }
            }
        }
        for (ManaBlockController controller : this.controllers) {
            if (controller instanceof MachineController machine) {
                try {
                    machine.syncBody();
                } catch (RuntimeException failure) {
                    plugin.getLogger().log(java.util.logging.Level.WARNING, "机器家具更新失败 " + machine.position(), failure);
                }
            }
            try {
                controller.serverTick();
            } catch (Throwable throwable) {
                // 单个方块炸了不能拖垮整条产线：摘掉它并留个日志
                this.plugin.getLogger().warning("方块实体 tick 失败，已从调度里摘除："
                        + throwable);
                unregister(controller);
            }
        }
    }
}
