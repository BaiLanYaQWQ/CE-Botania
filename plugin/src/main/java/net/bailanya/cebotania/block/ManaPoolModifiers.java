package net.bailanya.cebotania.block;

import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;

final class ManaPoolModifiers {

    private static final Key MANA_VOID = Key.of("botania", "mana_void");
    private static final Direction[] HORIZONTAL = {
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
    };

    private ManaPoolModifiers() {
    }

    static boolean hasManaVoid(CEWorld world, BlockPos pos) {
        return world != null && pos != null && isBlock(
                world.getBlockStateAtIfLoaded(pos.x(), pos.y() - 1, pos.z()), MANA_VOID);
    }

    static int linkedBellows(CEWorld world, BlockPos pos) {
        int count = 0;
        for (Direction side : HORIZONTAL) {
            var neighbor = world.getBlockStateAtIfLoaded(
                    pos.x() + side.stepX(), pos.y(), pos.z() + side.stepZ());
            if (isBlock(neighbor, BellowsBehavior.KEY)) {
                var facing = neighbor.getProperty(BellowsBehavior.FACING);
                if (facing != null && neighbor.get(facing) == side.opposite()) {
                    count++;
                }
            }
        }
        return count;
    }

    private static boolean isBlock(ImmutableBlockState state, Key id) {
        return state != null && !state.isEmpty() && id.equals(state.owner().value().id());
    }
}
