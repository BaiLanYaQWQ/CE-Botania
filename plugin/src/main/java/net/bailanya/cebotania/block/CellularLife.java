package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.Comparator;
import java.util.HashMap;
import java.util.TreeMap;

import static net.bailanya.cebotania.block.CellController.DEAD;

/** Synchronous, same-level Conway simulation for a powered Dandelifeon. */
final class CellularLife {
    static final int RANGE = 12;
    private static final int CONSUME = -2;
    private static final int CAP = 100;
    private final int radius;

    CellularLife(int radius) {
        this.radius = radius;
    }

    int radius() { return radius; }

    private static final class Update {
        int old = DEAD, oldest = DEAD, count, next;
    }

    int tick(Block flower, CEWorld storage, BlockPos center, long time, int interval) {
        long phase = time % interval;
        if ((phase != 0 && phase != interval - 1) || !powered(flower)) return 0;
        var world = flower.getWorld();
        // 只记录活细胞与可能出生的邻格，按上游 x、z 顺序应用，避免按存档半径分配方阵。
        var changes = new TreeMap<BlockPos, Update>(Comparator.comparingInt(BlockPos::x).thenComparingInt(BlockPos::z));
        var active = new HashMap<BlockPos, Boolean>();
        long edge = (long) radius + 1;
        java.util.function.BiConsumer<Integer, Integer> visit = (cx, cz) -> {
            var chunk = storage.getChunkAtIfLoaded(cx, cz);
            if (chunk == null) return;
            for (var entity : chunk.blockEntities()) {
                var pos = entity.pos;
                if (pos.y() != center.y()) continue;
                int distance = Math.max(Math.abs(pos.x() - center.x()), Math.abs(pos.z() - center.z()));
                if (distance > edge) continue;
                var cell = entity.controller.get(CellController.class, 0);
                if (cell == null) continue;
                if (phase != 0) {
                    if (distance <= radius) cell.claim(center);
                    continue;
                }
                int age = cell.generation();
                if (age < 0) continue;
                if (distance == edge) {
                    var parent = cell.parent();
                    if (parent == null || !active.computeIfAbsent(parent, p -> activeParent(storage, world, p))) continue;
                    age /= 4;
                } else changes.computeIfAbsent(pos, k -> new Update()).old = age;
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    var neighbor = pos.offset(dx, 0, dz);
                    if (Math.abs(neighbor.x() - center.x()) > radius || Math.abs(neighbor.z() - center.z()) > radius) continue;
                    var update = changes.computeIfAbsent(neighbor, k -> new Update());
                    update.count++;
                    update.oldest = Math.max(update.oldest, age);
                }
            }
        };
        // 常规花只查询周边区块。超大半径改遍历已加载区块，避免空跑数十亿坐标。
        long minX = (center.x() - edge) >> 4, maxX = (center.x() + edge) >> 4;
        long minZ = (center.z() - edge) >> 4, maxZ = (center.z() + edge) >> 4;
        if (edge <= 128) {
            for (int x = (int) minX; x <= maxX; x++) for (int z = (int) minZ; z <= maxZ; z++) visit.accept(x, z);
        } else {
            for (var chunk : world.getLoadedChunks()) {
                int x = chunk.getX(), z = chunk.getZ();
                if (x >= minX && x <= maxX && z >= minZ && z <= maxZ) visit.accept(x, z);
            }
        }
        boolean wipe = false;
        int reward = 0;
        for (var entry : changes.entrySet()) {
            var pos = entry.getKey();
            var u = entry.getValue();
            u.next = u.old == DEAD ? (u.count == 3 ? u.oldest + 1 : DEAD)
                    : (u.count == 2 || u.count == 3 ? u.old + 1 : DEAD);
            if (u.next >= 0 && Math.abs(pos.x() - center.x()) <= 1 && Math.abs(pos.z() - center.z()) <= 1) {
                if (u.old == 1) u.next = DEAD;
                else {
                    wipe = true;
                    if (available(storage, world, pos)) reward += u.next;
                    u.next = CONSUME;
                }
            }
        }
        for (var entry : changes.entrySet()) {
            var pos = entry.getKey();
            var u = entry.getValue();
            if (u.next == CONSUME || u.next == u.old) continue;
            int value = wipe ? DEAD : Math.min(CAP, u.next);
            if (value == DEAD && u.old == DEAD) continue;
            var cell = CellController.at(storage, pos);
            boolean newborn = cell == null;
            if (newborn && value >= 0 && available(storage, world, pos)) {
                var block = world.getBlockAt(pos.x(), pos.y(), pos.z());
                if (CraftEngineBlocks.place(block.getLocation(), CellController.ID, false)) cell = CellController.at(storage, pos);
            }
            if (cell != null) cell.advance(center, value, time, newborn);
        }
        return reward;
    }

    private static boolean activeParent(CEWorld storage, World world, BlockPos parent) {
        var entity = storage.getBlockEntityAtIfLoaded(parent, false);
        var flower = entity == null ? null : entity.controller.get(FlowerController.class, 0);
        return flower != null && flower.flowerId().equals("dandelifeon")
                && powered(world.getBlockAt(parent.x(), parent.y(), parent.z()));
    }

    private static boolean powered(Block flower) {
        return flower.isBlockPowered() || flower.getBlockPower() > 0;
    }

    private static boolean available(CEWorld storage, World world, BlockPos pos) {
        if (!world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) return false;
        var block = world.getBlockAt(pos.x(), pos.y(), pos.z());
        return block.isEmpty() && ApothecaryController.at(block) == null && SpreaderController.at(storage, pos) == null;
    }
}
