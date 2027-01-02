package net.bailanya.cebotania.bauble;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class TinyPlanet {
    static final String ID = "botania:tiny_planet";
    private static final int RANGE = 8;

    /**
     * 已加载的魔力环绕器方块（botania:tiny_planet_block）的中心登记表。
     *
     * <p>方块环绕器与佩戴的环绕器共用 {@code ManaBursts} 的偏转路径：主代理每 tick
     * 把 {@link #appendBlockCenters(List)} 追加到传给 {@code bursts().tick(planets)}
     * 的列表即可。方块控制器在加载/构造时登记、卸载/拆除时注销，所以这里只保存
     * 真正在场（已加载）的方块。</p>
     */
    private static final Set<BlockCenter> BLOCK_CENTERS = ConcurrentHashMap.newKeySet();

    private TinyPlanet() {}

    /** 方块环绕器的唯一标识：世界 + 方块坐标（方块位置，不是实体的浮点位置）。 */
    private record BlockCenter(World world, int x, int y, int z) {}

    /**
     * 登记一个已加载的方块环绕器。由 {@code TinyPlanetBlockController} 调用；
     * 同一坐标重复登记会自动去重。
     */
    public static void addBlockCenter(World world, int x, int y, int z) {
        if (world != null) {
            BLOCK_CENTERS.add(new BlockCenter(world, x, y, z));
        }
    }

    /** 注销方块环绕器（区块卸载、方块实体移除或方块被拆除时调用）。 */
    public static void removeBlockCenter(World world, int x, int y, int z) {
        if (world != null) {
            BLOCK_CENTERS.remove(new BlockCenter(world, x, y, z));
        }
    }

    /**
     * 把所有已加载的方块环绕器中心追加进 {@code planets} 列表。
     *
     * <p>中心取方块坐标 + 0.5（与上游 {@code TinyPlanetBlockEntity} 传入
     * {@code TinyPlanetItem.applyEffect(level, x + 0.5, y + 0.5, z + 0.5)} 的坐标一致）。
     * 主代理在每 tick 组 planets 列表时，配合佩戴者眼睛位置一起调用即可：</p>
     *
     * <pre>{@code
     * if (TinyPlanet.wornBy(player, equipment)) planets.add(player.getEyeLocation());
     * TinyPlanet.appendBlockCenters(planets);
     * tickBus.bursts().tick(planets);
     * }</pre>
     */
    public static void appendBlockCenters(List<Location> planets) {
        if (planets == null) {
            return;
        }
        for (var center : BLOCK_CENTERS) {
            World world = center.world();
            if (world == null) {
                continue;
            }
            try {
                // 世界被卸载重载后，旧 World 对象会失效：顺手摘掉，避免残留。
                if (Bukkit.getWorld(world.getName()) != world) {
                    BLOCK_CENTERS.remove(center);
                    continue;
                }
                if (!world.isChunkLoaded(center.x() >> 4, center.z() >> 4)) {
                    continue;
                }
            } catch (Throwable ignored) {
                continue;
            }
            planets.add(new Location(world, center.x() + 0.5, center.y() + 0.5, center.z() + 0.5));
        }
    }

    /**
     * 清空方块环绕器登记。可选：由主代理在插件 {@code onDisable} 中调用，
     * 防止插件热重载时静态表里残留旧世界引用。
     */
    public static void clearBlockCenters() {
        BLOCK_CENTERS.clear();
    }

    public static boolean wornBy(Player wearer, BaubleEquipment equipment) {
        return ID.equals(equipment.equippedId(wearer, BaubleSlot.CHARM.ordinal()));
    }

    /**
     * 后继透镜批次的接入点（本批未实现，对齐上游 {@code TinyPlanetExempt}）：
     * 上游 {@code TinyPlanetItem.applyEffect} 在偏转每个脉冲前会检查脉冲源透镜：
     * 若透镜实现了 {@code TinyPlanetExempt} 且 {@code shouldPull(lens)} 为 false，
     * 则该脉冲不被任何环绕器（佩戴或方块）吸引（例如会改变轨迹 / 的透镜）。
     * 当前简化版 {@code ManaBursts.Burst.tick} 在调用 {@link #inRange}/{@link #target}
     * 的循环里尚未带透镜数据，接入时应在那里先做这个豁免判断；方块环绕器共用同一条
     * 路径，因此无需在此处重复处理。
     */
    public static boolean inRange(Location center, Location position) {
        return center.getWorld().equals(position.getWorld())
                && Math.abs(center.getX() - position.getX()) <= RANGE
                && Math.abs(center.getY() - position.getY()) <= RANGE
                && Math.abs(center.getZ() - position.getZ()) <= RANGE;
    }

    public static Vector target(Location center, int orbit) {
        double radius = Math.min(7.5, (Math.max(40, orbit) - 40) / 40.0 + 1.5);
        double angle = Math.toRadians((orbit % 36) * 10);
        return center.toVector().add(new Vector(Math.cos(angle) * radius, 0, Math.sin(angle) * radius));
    }
}
