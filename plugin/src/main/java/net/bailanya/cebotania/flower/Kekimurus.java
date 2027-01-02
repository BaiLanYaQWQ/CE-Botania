package net.bailanya.cebotania.flower;

import org.bukkit.GameEvent;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Cake;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;

/** 贪食花按原版 findClosestMatch 的曼哈顿距离和同距顺序寻找蛋糕。 */
public final class Kekimurus {
    private static final int RANGE = 5;
    private record Offset(int x, int y, int z) {}
    private static final Offset[] SEARCH = offsets();

    private Kekimurus() {}

    private static Offset[] offsets() {
        var result = new ArrayList<Offset>();
        for (int distance = 1; distance <= 3 * RANGE; distance++) {
            for (int x = -RANGE; x <= RANGE; x++) {
                for (int y = -RANGE; y <= RANGE; y++) {
                    int z = distance - Math.abs(x) - Math.abs(y);
                    if (z < 0 || z > RANGE) continue;
                    result.add(new Offset(x, y, z));
                    if (z != 0) result.add(new Offset(x, y, -z));
                }
            }
        }
        return result.toArray(Offset[]::new);
    }

    public static boolean eatSlice(Block flower) {
        var world = flower.getWorld();
        for (var delta : SEARCH) {
            int x = flower.getX() + delta.x, y = flower.getY() + delta.y, z = flower.getZ() + delta.z;
            if (y < world.getMinHeight() || y >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) continue;
            var block = world.getBlockAt(x, y, z);
            if (block.getType() != Material.CAKE || !(block.getBlockData() instanceof Cake cake)) continue;
            var at = block.getLocation().toCenterLocation();
            if (cake.getBites() == cake.getMaximumBites()) {
                block.setType(Material.AIR);
                world.sendGameEvent(null, GameEvent.BLOCK_DESTROY, at.toVector());
            } else {
                cake.setBites(cake.getBites() + 1);
                block.setBlockData(cake);
            }
            var mouth = flower.getLocation().add(.5, .75, .5);
            world.sendGameEvent(null, GameEvent.EAT, mouth.toVector());
            world.playSound(mouth, Sound.ENTITY_GENERIC_EAT, SoundCategory.BLOCKS, 1f,
                    ThreadLocalRandom.current().nextFloat(.5f, 1f));
            world.spawnParticle(Particle.ITEM, mouth, 5, .1, .1, .1, .05, ItemStack.of(Material.CAKE));
            return true;
        }
        return false;
    }
}
