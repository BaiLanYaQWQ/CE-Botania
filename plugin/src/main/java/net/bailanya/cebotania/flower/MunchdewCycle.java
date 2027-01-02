package net.bailanya.cebotania.flower;

import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.GameEvent;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Leaves;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 咀叶花：每 4 刻在水平 8 格、上方 16 格内吃一片透气树叶得 160 魔力，中断后冷却 1,600 刻。
 */
public final class MunchdewCycle {
    public static final int CAPACITY = 10000;
    private static final int MANA_PER_LEAF = 160;
    private static final int COOLDOWN_TICKS = 1600;
    private static final int RANGE = 8;
    private static final int RANGE_Y = 16;
    private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH,
            BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
    private int cooldown;
    private boolean generating;
    private boolean dirty;
    private record Candidate(Block block, float score) {}

    public long tick(Block flower, long gameTime, long mana, long capacity) {
        dirty = false;
        if (cooldown > 0) {
            cooldown--;
            dirty = true;
            return 0;
        }
        if ((gameTime + FlowerLogic.seedAt(flower.getX(), flower.getY(), flower.getZ())) % 4 != 0) return 0;
        if (capacity - mana >= MANA_PER_LEAF && eatLeaves(flower)) {
            if (!generating) {
                generating = true;
                dirty = true;
            }
            return MANA_PER_LEAF;
        }
        if (generating) {
            generating = false;
            cooldown = COOLDOWN_TICKS;
            dirty = true;
        }
        return 0;
    }

    private boolean eatLeaves(Block flower) {
        World world = flower.getWorld();
        int minY = world.getMinHeight(), maxY = world.getMaxHeight();
        List<Candidate> candidates = new ArrayList<>();
        float max = 0;
        var random = ThreadLocalRandom.current();
        for (int dx = -RANGE; dx <= RANGE; dx++) {
            for (int dz = -RANGE; dz <= RANGE; dz++) {
                int x = flower.getX() + dx, z = flower.getZ() + dz;
                if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int dy = 0; dy <= RANGE_Y; dy++) {
                    int y = flower.getY() + dy;
                    if (y < minY || y >= maxY) continue;
                    Block block = world.getBlockAt(x, y, z);
                    if (!Tag.LEAVES.isTagged(block.getType())) continue;
                    boolean exposed = false;
                    for (BlockFace face : SIDES) {
                        if (block.getRelative(face).getType().isAir()) {
                            exposed = true;
                            break;
                        }
                    }
                    if (!exposed) continue;
                    int distance = block.getBlockData() instanceof Leaves leaves ? leaves.getDistance() : 1;
                    float score = distance + 2.0f * random.nextFloat();
                    if (score > max) max = score;
                    candidates.add(new Candidate(block, score));
                }
            }
        }
        if (candidates.isEmpty()) return false;
        final float cutoff = max - 1.0f;
        candidates.removeIf(candidate -> candidate.score() < cutoff);
        Block broken = candidates.get(random.nextInt(candidates.size())).block();
        var state = broken.getBlockData();
        broken.setType(Material.AIR, false);
        world.spawnParticle(Particle.BLOCK, flower.getLocation().add(.5, .75, .5), 5, .1, .1, .1, .03, state);
        world.sendGameEvent(null, GameEvent.BLOCK_DESTROY, broken.getLocation().add(.5, .5, .5).toVector());
        return true;
    }

    public boolean active() { return cooldown > 0 || generating; }
    public boolean generating() { return generating; }
    public boolean dirty() { return dirty; }
    public int cooldown() { return cooldown; }

    public void save(CompoundTag tag) {
        tag.putInt("munchCooldown", cooldown);
        tag.putBoolean("munchGenerating", generating);
    }

    public void load(CompoundTag tag) {
        cooldown = Math.max(0, tag.getInt("munchCooldown", 0));
        generating = tag.getBoolean("munchGenerating", false);
    }
}
