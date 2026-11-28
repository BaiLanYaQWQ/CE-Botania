package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;

/** 魔源风箱在放置时朝向玩家看的水平方向。 */
public final class BellowsBehavior extends BukkitBlockBehavior {

    public static final Key KEY = Key.of("botania", "bellows");
    static final String FACING = "facing";

    private BellowsBehavior(BlockDefinition block) {
        super(block);
    }

    public static BlockBehaviorFactory<BellowsBehavior> factory() {
        return (block, section) -> new BellowsBehavior(block);
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var facing = state.getProperty(FACING);
        return facing == null ? state : ImmutableBlockState.with(state, facing, context.getHorizontalDirection());
    }
}
