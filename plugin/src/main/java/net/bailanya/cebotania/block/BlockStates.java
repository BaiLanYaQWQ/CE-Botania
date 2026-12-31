package net.bailanya.cebotania.block;

import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.property.Property;

/** 精灵门核心开关和门面方向。魔力池与花药台由家具变体显示。 */
public final class BlockStates {

    private BlockStates() {
    }

    /** 为使用旧版方块状态的扩展保留。 */
    public static final String FILLED = "filled";

    /** 精灵门核心的开启属性名。 */
    public static final String OPEN = "open";

    /** 精灵门通道的薄片朝向属性名。 */
    public static final String ALONG_X = "along_x";

    /** 精灵门通道：切换薄片朝向（true = 沿 x 平面，南北框架用）。 */
    public static boolean setAlongX(BlockEntity entity, boolean alongX) {
        return setBoolean(entity, ALONG_X, alongX);
    }

    /** 精灵门核心：切换开启/关闭外观。 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static boolean setPortalOpen(BlockEntity entity, boolean open) {
        if (entity == null || entity.world == null || entity.world.getBlockEntityAtIfLoaded(entity.pos) != entity) {
            return false;
        }
        ImmutableBlockState state = entity.blockState();
        if (state == null) {
            return false;
        }
        Property property = state.getProperty(OPEN);
        if (property == null) {
            return false;
        }
        var pos = entity.pos;
        var world = entity.world.world();
        var next = ImmutableBlockState.with(state, property, open);
        var liveState = world.getBlockState(pos.x(), pos.y(), pos.z());
        if (!liveState.ownerId().equals(next.customBlockState().ownerId())) {
            return false;
        }
        if (liveState.registryId() != next.customBlockState().registryId()) {
            // 更新服务器原版区块并同步客户端，同时保留 CE 方块实体和控制器。
            world.setBlockState(pos.x(), pos.y(), pos.z(), next.customBlockState(),
                    UpdateFlags.UPDATE_CLIENTS | UpdateFlags.UPDATE_SKIP_ALL_SIDEEFFECTS);
        } else if (state == next) {
            return false;
        }
        entity.world.setBlockStateAtIfLoaded(pos, next);
        entity.setBlockState(next);
        return true;
    }

    public static boolean setFilled(BlockEntity entity, boolean filled) {
        return setBoolean(entity, FILLED, filled);
    }

    /** 通用：把某个布尔属性设成指定值。 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean setBoolean(BlockEntity entity, String name, boolean value) {
        if (entity == null || entity.world == null || entity.pos == null) {
            return false;
        }
        ImmutableBlockState state = entity.blockState();
        if (state == null) {
            return false;
        }
        Property property = state.getProperty(name);
        if (property == null) {
            return false;
        }
        Object current = state.get(property);
        if (Boolean.valueOf(value).equals(current)) {
            return false;
        }
        ImmutableBlockState next = ImmutableBlockState.with(state, property, value);
        entity.world.setBlockStateAtIfLoaded(entity.pos, next);
        entity.setBlockState(next);
        return true;
    }
}
