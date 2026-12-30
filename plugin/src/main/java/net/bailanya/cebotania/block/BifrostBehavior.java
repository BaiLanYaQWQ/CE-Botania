package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.bailanya.cebotania.platform.Platform;
import org.bukkit.block.Block;
import org.bukkit.event.block.BlockSpreadEvent;

/** Only segments created by the avatar are temporary. Never remove an older build. */
final class BifrostBehavior extends BukkitBlockBehavior implements EntityBlock {
    static final Key KEY = Key.of("botania:bifrost");
    BifrostBehavior(BlockDefinition block) { super(block); }
    @Override public void initControllerId(int index) {}
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) { return new Segment(entity); }

    static boolean extend(CEWorld world, Block source, Block block) {
        var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        boolean fresh = block.getType().isAir();
        if (fresh) {
            var next = block.getState();
            next.setBlockData(CraftEngineBlocks.getBukkitBlockData(CraftEngineBlocks.byId(KEY).defaultState()));
            if (!new BlockSpreadEvent(block, source, next).callEvent() || !block.getType().isAir()
                    || !CraftEngineBlocks.place(block.getLocation(), KEY, false)) return false;
        }
        var entity = world.getBlockEntityAtIfLoaded(pos);
        var segment = entity == null ? null : entity.controller.get(Segment.class, 0);
        if (segment == null || !fresh && (segment.ticks < 0 || segment.ticks >= 2)) return false;
        segment.ticks = fresh ? 10 : segment.ticks + 10;
        segment.markChanged();
        return true;
    }

    static final class Segment extends ManaBlockController {
        private int ticks = -1;
        Segment(BlockEntity entity) { super(entity, 0); }
        @Override protected String rootKey() { return "cebotania:bifrost"; }
        @Override protected void saveExtra(CompoundTag tag) { tag.putInt("ticks", ticks); }
        @Override protected void loadExtra(CompoundTag tag) { ticks = tag.getInt("ticks", -1); }
        @Override public void serverTick() {
            if (ticks < 0) return;
            if (ticks == 0) {
                if (world().getBlockEntityAtIfLoaded(position()) == blockEntity()) {
                    CraftEngineBlocks.remove(Platform.blockAt(world(), position()), false);
                }
            } else {
                ticks--;
                markChanged();
            }
        }
    }
}
