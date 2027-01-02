package net.bailanya.cebotania.block;

import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.CEWorld;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** 坐标原点为青金石块（成型后为附魔台），长轴由六座魔力水晶决定。 */
enum ManaEnchanterStructure {
    X(Direction.Axis.X), Z(Direction.Axis.Z);

    enum Check { VALID, INVALID, UNLOADED }

    private static final String PROPERTY = "facing";
    private static final Key PYLON = Key.of("botania:mana_pylon");
    private static final Set<Key> FLOWERS = new HashSet<>();
    // 下层的中心也必须是黑曜石。空位不限制方块，尤其不能要求花下方是空气。
    private static final String[] BASE = {" BBB ", "B B B", "BBBBB", "B B B", " BBB "};
    private static final int[][] PYLONS = {{-5, 0}, {5, 0}, {-4, 3}, {4, 3}, {-4, -3}, {4, -3}};

    static {
        for (var dye : DyeColor.values()) {
            var color = dye.name().toLowerCase(Locale.ROOT);
            FLOWERS.add(Key.of("botania", color + "_mystical_flower"));
            FLOWERS.add(Key.of("botania", color + "_shiny_flower"));
            FLOWERS.add(Key.of("botania", "potted_" + color + "_mystical_flower"));
            // 兼容尚未迁移的旧包；现行包不生成这两种花。
            FLOWERS.add(Key.of("botania", color + "_floating_flower"));
            FLOWERS.add(Key.of("botania", "potted_" + color + "_shiny_flower"));
        }
    }

    private final Direction.Axis value;

    ManaEnchanterStructure(Direction.Axis value) { this.value = value; }

    static ManaEnchanterStructure read(ImmutableBlockState state) {
        var property = state.<Direction.Axis>getProperty(PROPERTY);
        // 旧存档无属性，或被命令写入了竖轴时，按默认横轴处理。
        return property != null && state.get(property) == Direction.Axis.Z ? Z : X;
    }

    static ImmutableBlockState forPlacement(CEWorld storage, Block center, ImmutableBlockState state) {
        var property = state.<Direction.Axis>getProperty(PROPERTY);
        if (storage == null || property == null) return null;
        // 上游先匹配未旋转的图案，对应长轴为南北。
        for (var axis : new ManaEnchanterStructure[]{Z, X}) {
            if (axis.check(storage, center) == Check.VALID) return state.with(property, axis.value);
        }
        return null;
    }

    private int dx(int[] offset) { return offset[this == X ? 0 : 1]; }
    private int dz(int[] offset) { return offset[this == X ? 1 : 0]; }

    private boolean loaded(CEWorld storage, Block center) {
        int rx = this == X ? 5 : 3, rz = this == X ? 3 : 5;
        for (int x = (center.getX() - rx) >> 4; x <= (center.getX() + rx) >> 4; x++) {
            for (int z = (center.getZ() - rz) >> 4; z <= (center.getZ() + rz) >> 4; z++) {
                if (!center.getWorld().isChunkLoaded(x, z) || storage.getChunkAtIfLoaded(x, z) == null) return false;
            }
        }
        return true;
    }

    Check check(CEWorld storage, Block center) {
        if (!loaded(storage, center)) return Check.UNLOADED;
        if (center.getY() <= center.getWorld().getMinHeight()
                || center.getY() + 1 >= center.getWorld().getMaxHeight()) return Check.INVALID;
        for (int z = -2; z <= 2; z++) {
            for (int x = -2; x <= 2; x++) {
                if (BASE[z + 2].charAt(x + 2) == 'B') {
                    var type = center.getRelative(x, -1, z).getType();
                    if (type != Material.OBSIDIAN && type != Material.CRYING_OBSIDIAN) return Check.INVALID;
                }
                if (Math.abs(x) == 1 && Math.abs(z) == 1 && !flower(storage, center, x, z)) return Check.INVALID;
            }
        }
        for (var offset : PYLONS) {
            int x = dx(offset), z = dz(offset);
            var state = storage.getBlockStateAtIfLoaded(center.getX() + x, center.getY() + 1, center.getZ() + z);
            if (state == null || state.isEmpty() || !PYLON.equals(state.owner().value().id())
                    || !flower(storage, center, x, z)) return Check.INVALID;
        }
        return Check.VALID;
    }

    private static boolean flower(CEWorld storage, Block center, int x, int z) {
        var state = storage.getBlockStateAtIfLoaded(center.getX() + x, center.getY(), center.getZ() + z);
        return state != null && !state.isEmpty() && FLOWERS.contains(state.owner().value().id());
    }

    void drawLinks(Block center) {
        var at = center.getLocation().add(.5, 1.25, .5);
        for (var offset : PYLONS) {
            center.getWorld().spawnParticle(Particle.ENCHANT, at, 0, dx(offset), 1.0, dz(offset), 1.0);
        }
    }
}
