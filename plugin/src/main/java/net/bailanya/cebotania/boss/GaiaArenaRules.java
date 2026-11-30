package net.bailanya.cebotania.boss;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import org.bukkit.Material;
import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.List;

/** Gaia ritual geometry from the pinned Botania 1.20.x reference. */
public final class GaiaArenaRules {
    public static final int ARENA_RANGE = 12;
    public static final int ARENA_HEIGHT = 5;
    private static final int[][] PYLONS = {{4, 1, 4}, {4, 1, -4}, {-4, 1, 4}, {-4, 1, -4}};

    private GaiaArenaRules() {}

    public record Validation(boolean valid, String reason) {
        static Validation ok() { return new Validation(true, ""); }
        static Validation fail(String reason) { return new Validation(false, reason); }
    }

    public static Validation validate(Block beacon) {
        if (beacon == null || beacon.getType() != Material.BEACON) {
            return Validation.fail("信标方块不存在。");
        }
        if (beacon.getWorld().getDifficulty() == org.bukkit.Difficulty.PEACEFUL) {
            return Validation.fail("和平难度无法召唤盖亚守护者。");
        }
        if (beacon.getY() - 2 < beacon.getWorld().getMinHeight()
                || beacon.getY() + ARENA_HEIGHT >= beacon.getWorld().getMaxHeight()) {
            return Validation.fail("信标离世界高度边界太近，无法容纳盖亚仪式场地。");
        }

        var world = beacon.getWorld();
        int minChunkX = (beacon.getX() - ARENA_RANGE) >> 4;
        int maxChunkX = (beacon.getX() + ARENA_RANGE) >> 4;
        int minChunkZ = (beacon.getZ() - ARENA_RANGE) >> 4;
        int maxChunkZ = (beacon.getZ() + ARENA_RANGE) >> 4;
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (!world.isChunkLoaded(chunkX, chunkZ)) {
                    return Validation.fail("仪式场地有区块尚未加载，请靠近并等待场地加载后重试。");
                }
            }
        }

        for (int[] offset : PYLONS) {
            Block pylon = world.getBlockAt(beacon.getX() + offset[0], beacon.getY() + offset[1],
                    beacon.getZ() + offset[2]);
            var custom = CraftEngineBlocks.getCustomBlockState(pylon);
            if (custom == null || custom.isEmpty()
                    || !custom.owner().value().id().asString().equals("botania:gaia_pylon")) {
                return Validation.fail("信标四角各需一座盖亚水晶（相对坐标 ±4、Y+1）。");
            }
        }

        List<String> problems = new ArrayList<>();
        for (int x = -ARENA_RANGE; x <= ARENA_RANGE; x++) {
            for (int z = -ARENA_RANGE; z <= ARENA_RANGE; z++) {
                if ((Math.abs(x) == 4 && Math.abs(z) == 4) || x * x + z * z > ARENA_RANGE * ARENA_RANGE) {
                    continue;
                }
                boolean hasFloor = false;
                for (int y = -2; y <= ARENA_HEIGHT; y++) {
                    if (x == 0 && y == 0 && z == 0) {
                        continue; // Beacon
                    }
                    Block block = world.getBlockAt(beacon.getX() + x, beacon.getY() + y, beacon.getZ() + z);
                    boolean collision = hasCollision(block);
                    if (y < 0 && collision) {
                        hasFloor = true;
                    }
                    if (y == 0 && !hasFloor) {
                        problems.add("场地地面不完整（相对坐标 " + x + "," + z + "）。");
                    }
                    if (y >= 0 && collision && !isBlacklisted(block)) {
                        problems.add("场地上方被方块阻挡（相对坐标 " + x + "," + y + "," + z + "）。");
                    }
                    if (problems.size() >= 3) {
                        return Validation.fail(String.join(" ", problems));
                    }
                }
            }
        }
        return problems.isEmpty() ? Validation.ok() : Validation.fail(String.join(" ", problems));
    }

    private static boolean hasCollision(Block block) {
        return !block.getCollisionShape().getBoundingBoxes().isEmpty();
    }

    /** Matches Botania's gaia_break_blacklist tag at the pinned reference revision. */
    private static boolean isBlacklisted(Block block) {
        if (block.getType() == Material.BEACON) return true;
        var custom = CraftEngineBlocks.getCustomBlockState(block);
        if (custom == null || custom.isEmpty()) return false;
        String id = custom.owner().value().id().asString();
        return id.equals("botania:mana_pylon") || id.equals("botania:natura_pylon")
                || id.equals("botania:gaia_pylon");
    }
}
