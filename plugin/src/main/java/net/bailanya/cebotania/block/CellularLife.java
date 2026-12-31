package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static net.bailanya.cebotania.block.CellController.DEAD;

/** Synchronous, same-level Conway simulation for a powered Dandelifeon. */
final class CellularLife {
    static final int RANGE = 12;
    private static final int CONSUME = -2;
    private static final int CAP = 100;
    private final int radius;
    private final int width;
    private final int[] life;
    private final int[] next;
    private final int[] neighbors;

    CellularLife(int radius) {
        this.radius = radius;
        width = radius * 2 + 3;
        life = new int[width * width];
        next = new int[life.length];
        neighbors = new int[]{-width-1, -width, -width+1, -1, 1, width-1, width, width+1};
    }

    int radius() { return radius; }

    int tick(Block flower, CEWorld storage, BlockPos center, long time, int interval) {
        long phase = time % interval;
        if ((phase != 0 && phase != interval - 1) || !powered(flower)) return 0;
        var world = flower.getWorld();
        // Claim newly placed edge cells one tick early so adjacent gardens share the same snapshot.
        if (phase != 0) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    var cell = CellController.at(storage, center.offset(x, 0, z));
                    if (cell != null) cell.claim(center);
                }
            }
            return 0;
        }
        snapshot(storage, center, world);
        boolean wipe = false;
        int reward = 0;
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                int i = index(x, z);
                int count = 0, oldest = DEAD;
                for (int delta : neighbors) {
                    int neighbor = life[i + delta];
                    if (neighbor >= 0) {
                        count++;
                        oldest = Math.max(neighbor, oldest);
                    }
                }
                int old = life[i];
                int value = old == DEAD ? (count == 3 ? oldest + 1 : DEAD)
                        : (count == 2 || count == 3 ? old + 1 : DEAD);
                if (value >= 0 && Math.abs(x) <= 1 && Math.abs(z) <= 1) {
                    if (old == 1) value = DEAD;
                    else {
                        wipe = true;
                        if (available(storage, world, center.offset(x, 0, z))) reward += value;
                        value = CONSUME;
                    }
                }
                next[i] = value;
            }
        }
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                int i = index(x, z);
                if (next[i] == CONSUME || next[i] == life[i]) continue;
                int value = wipe ? DEAD : Math.min(CAP, next[i]);
                if (value == DEAD && life[i] == DEAD) continue;
                var pos = center.offset(x, 0, z);
                var cell = CellController.at(storage, pos);
                boolean newborn = cell == null;
                if (newborn && value >= 0 && available(storage, world, pos)) {
                    var block = world.getBlockAt(pos.x(), pos.y(), pos.z());
                    if (CraftEngineBlocks.place(block.getLocation(), CellController.ID, false)) cell = CellController.at(storage, pos);
                }
                if (cell != null) cell.advance(center, value, time, newborn);
            }
        }
        return reward;
    }

    private int index(int x, int z) {
        return (x + radius + 1) * width + z + radius + 1;
    }

    private void snapshot(CEWorld storage, BlockPos center, World world) {
        Arrays.fill(life, DEAD);
        Map<BlockPos, Boolean> active = new HashMap<>();
        int edge = radius + 1;
        for (int x = -edge; x <= edge; x++) {
            for (int z = -edge; z <= edge; z++) {
                var cell = CellController.at(storage, center.offset(x, 0, z));
                if (cell == null || cell.generation() < 0) continue;
                if (Math.abs(x) == edge || Math.abs(z) == edge) {
                    var parent = cell.parent();
                    if (parent == null || !active.computeIfAbsent(parent, p -> activeParent(storage, world, p))) continue;
                    life[index(x, z)] = cell.generation() / 4;
                } else life[index(x, z)] = cell.generation();
            }
        }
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
