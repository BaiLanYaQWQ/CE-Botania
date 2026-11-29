package net.bailanya.cebotania.flower;

import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Levelled;

import java.util.concurrent.ThreadLocalRandom;

public final class ThermalilyCycle {
    private static final BlockFace[] NEIGHBORS = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST,
            BlockFace.NORTH_EAST, BlockFace.NORTH_WEST, BlockFace.SOUTH_EAST, BlockFace.SOUTH_WEST};
    private static final int[] WEIGHTS = {10, 5, 3, 2, 1, 1, 3, 3, 3, 2, 1, 1, 1, 2, 2};
    private int burn, cooldown, strength = 15;

    public int signal() { return burn > 0 ? 0 : strength; }

    public int tick(Block flower, boolean hasRoom) {
        if (burn > 0) {
            burn--;
            return 45;
        }
        if (cooldown > 0) cooldown--;
        if (!hasRoom) return 0;
        var random = ThreadLocalRandom.current();
        // Reservoir sampling gives every adjacent source the same chance without a shuffled list.
        Block source = null;
        int found = 0;
        for (var face : NEIGHBORS) {
            var block = flower.getRelative(face);
            if (block.getType() == Material.LAVA && block.getBlockData() instanceof Levelled fluid
                    && fluid.getLevel() == 0 && random.nextInt(++found) == 0) source = block;
        }
        if (source == null) return 0;
        source.setType(Material.AIR);
        if (cooldown == 0) {
            int roll = random.nextInt(40);
            int index = 0;
            while (roll >= WEIGHTS[index]) roll -= WEIGHTS[index++];
            strength = index + 1;
            burn = 600;
        }
        cooldown = 400 * strength;
        return 0;
    }

    public void save(CompoundTag tag) {
        tag.putInt("lavaBurn", burn);
        tag.putInt("lavaCooldown", cooldown);
        tag.putInt("lavaStrength", strength);
    }

    public void load(CompoundTag tag) {
        burn = Math.clamp(tag.getInt("lavaBurn", 0), 0, 600);
        strength = Math.clamp(tag.getInt("lavaStrength", 15), 1, 15);
        cooldown = Math.clamp(tag.getInt("lavaCooldown", 0), 0, 400 * strength);
    }

    public boolean active() { return burn > 0 || cooldown > 0; }
}
