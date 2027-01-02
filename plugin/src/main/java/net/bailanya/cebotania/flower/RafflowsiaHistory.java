package net.bailanya.cebotania.flower;

import net.bailanya.cebotania.recipe.Tags;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.List;

public final class RafflowsiaHistory {
    private static final int[] OUTPUT = {2000, 2100, 2200, 2300, 3280, 4033, 4657, 5150, 6622, 7860,
            10418, 12600, 14769, 16671, 19000, 25400, 33471, 40900, 47579, 53600, 59057, 64264, 69217,
            74483, 79352, 83869, 88059, 92129, 96669, 100940, 105239, 112044, 118442, 124612, 130583,
            136228, 141703, 178442, 213959, 247725, 279956, 313671, 345833, 377227, 437689, 495526, 553702, 638554};
    private final List<String> recent = new ArrayList<>();
    private int streak = -1, repeats;

    public int consume(Block flower, Tags tags) {
        var world = flower.getWorld();
        // 与 BlockPos.withinManhattan + findClosestMatch 相同的曼哈顿距离顺序，
        // 同距时按 x、y、+z/-z 的固定顺序取最近一朵。
        final int reach = 5;
        int minY = world.getMinHeight(), maxY = world.getMaxHeight() - 1;
        int ox = flower.getX(), oy = flower.getY(), oz = flower.getZ();
        for (int depth = 0; depth <= 3 * reach; depth++) {
            int maxX = Math.min(reach, depth);
            for (int dx = -maxX; dx <= maxX; dx++) {
                int remY = depth - Math.abs(dx);
                int maxDy = Math.min(reach, remY);
                for (int dy = -maxDy; dy <= maxDy; dy++) {
                    int dz = remY - Math.abs(dy);
                    if (dz > reach) continue;
                    for (int mirror = 0; mirror < (dz == 0 ? 1 : 2); mirror++) {
                        int x = ox + dx, y = oy + dy, z = oz + (mirror == 0 ? dz : -dz);
                        if (y < minY || y > maxY || !world.isChunkLoaded(x >> 4, z >> 4)) continue;
                        var block = world.getBlockAt(x, y, z);
                        if (block.isEmpty()) continue;
                        var state = CraftEngineBlocks.getCustomBlockState(block);
                        if (state == null || state.isEmpty()) continue;
                        String id = state.owner().value().id().asString();
                        if (id.equals("botania:rafflowsia")
                                || !tags.contains("botania:special_flowers", id)) continue;
                        if (CraftEngineBlocks.remove(block, false)) return score(id);
                    }
                }
            }
        }
        return -1;
    }

    public boolean hasHistory() { return !recent.isEmpty() || streak >= 0 || repeats > 0; }
    public String recentCsv() { return String.join(",", recent); }
    public int streakLength() { return streak; }
    public int repeats() { return repeats; }

    public void restore(String recentFlowers, int savedStreak, int savedRepeats) {
        recent.clear();
        if (recentFlowers != null && !recentFlowers.isBlank()) recent.addAll(List.of(recentFlowers.split(",")));
        streak = Math.clamp(savedStreak, -1, OUTPUT.length - 1);
        repeats = Math.max(0, savedRepeats);
    }

    private int score(String id) {
        int previous = recent.indexOf(id);
        int limit = OUTPUT.length - 1;
        if (previous >= 0) recent.remove(previous);
        recent.addFirst(id);
        if (recent.size() >= limit) recent.removeLast();
        streak = Math.min(streak + 1, previous < 0 ? limit : previous);
        if (streak != 0) repeats = 0;
        repeats = Math.clamp((long) repeats + 1, 1, Integer.MAX_VALUE);
        return OUTPUT[streak] / repeats;
    }

    public void save(CompoundTag tag) {
        tag.putString("recentFlowers", String.join(",", recent));
        tag.putInt("flowerStreak", streak);
        tag.putInt("flowerRepeats", repeats);
    }

    public void load(CompoundTag tag) {
        recent.clear();
        String history = tag.getString("recentFlowers", "");
        if (!history.isBlank()) recent.addAll(List.of(history.split(",")));
        streak = Math.clamp(tag.getInt("flowerStreak", -1), -1, OUTPUT.length - 1);
        repeats = Math.max(0, tag.getInt("flowerRepeats", 0));
    }
}
