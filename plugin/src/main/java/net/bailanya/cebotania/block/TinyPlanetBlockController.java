package net.bailanya.cebotania.block;

import net.bailanya.cebotania.bauble.TinyPlanet;
import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import org.bukkit.World;

/**
 * 魔力环绕器方块（botania:tiny_planet_block）的方块实体控制器。
 *
 * <p>只负责把已加载的方块坐标登记进 {@link TinyPlanet} 的静态表（主代理每 tick 调
 * {@link TinyPlanet#appendBlockCenters(java.util.List)} 并入 planets），实际偏转与三倍
 * 魔力损耗仍走 {@code ManaBursts} 里现成的 {@code TinyPlanet.inRange/target} 路径。</p>
 */
public final class TinyPlanetBlockController extends ManaBlockController {

    public TinyPlanetBlockController(BlockEntity entity) {
        super(entity, 0);
        // 运行时放置的方块实体不一定会走 onLoad，构造时就登记（集合去重，不重复）。
        registerCenter();
    }

    @Override
    protected String rootKey() {
        return "cebotania:tiny_planet_block";
    }

    @Override
    public void onLoad() {
        super.onLoad();
        registerCenter();
    }

    @Override
    public void onUnload() {
        unregisterCenter();
        super.onUnload();
    }

    @Override
    public void onRemove() {
        unregisterCenter();
        super.onRemove();
    }

    private void registerCenter() {
        var ceWorld = world();
        var pos = position();
        if (ceWorld == null || pos == null) {
            return;
        }
        World world = Platform.bukkit(ceWorld);
        if (world != null) {
            TinyPlanet.addBlockCenter(world, pos.x(), pos.y(), pos.z());
        }
    }

    private void unregisterCenter() {
        var ceWorld = world();
        var pos = position();
        if (ceWorld == null || pos == null) {
            return;
        }
        World world = Platform.bukkit(ceWorld);
        if (world != null) {
            TinyPlanet.removeBlockCenter(world, pos.x(), pos.y(), pos.z());
        }
    }
}
