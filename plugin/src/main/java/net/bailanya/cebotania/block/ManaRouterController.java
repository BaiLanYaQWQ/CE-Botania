package net.bailanya.cebotania.block;

import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;

/** Both the splitter and the void accept bursts without ever storing mana. */
public final class ManaRouterController extends DeviceController {
    private final boolean sink;

    ManaRouterController(BlockEntity entity, boolean sink) {
        super(entity, 0, 0);
        this.sink = sink;
    }

    @Override protected String rootKey() {
        return sink ? "cebotania:mana_void" : "cebotania:mana_distributor";
    }

    static ManaPoolController poolAt(CEWorld world, BlockPos pos, Direction side) {
        var entity = world.getBlockEntityAtIfLoaded(pos.relative(side));
        return entity == null ? null : entity.controller.get(ManaPoolController.class, 0);
    }

    @Override public long room() {
        if (sink) return Long.MAX_VALUE;
        for (var side : ManaPoolModifiers.HORIZONTAL) {
            var pool = poolAt(world(), position(), side);
            if (pool != null && pool.room() > 0) return Long.MAX_VALUE;
        }
        return 0;
    }

    @Override public long insert(long amount) {
        if (amount <= 0) return 0;
        if (sink) return amount;
        // Re-evaluate on impact. A pool can fill or unload while a burst is in flight.
        var pools = new ManaPoolController[4];
        int count = 0;
        for (var side : ManaPoolModifiers.HORIZONTAL) {
            var pool = poolAt(world(), position(), side);
            if (pool != null && pool.room() > 0) pools[count++] = pool;
        }
        if (count == 0) return 0;
        long share = amount / count;
        for (int i = 0; i < count; i++) pools[i].insert(share);
        // Botania discards both the integer remainder and overflow from individual shares.
        return amount;
    }
}
