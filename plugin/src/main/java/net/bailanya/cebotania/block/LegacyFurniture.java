package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.block.Block;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;

/** Keep the original block palettes readable until their chunks are loaded. */
public final class LegacyFurniture {
    private LegacyFurniture() {}

    static void register(Key key) {
        BlockBehaviors.register(key, (definition, config) -> new LegacyBlock(definition));
    }

    private static final class LegacyBlock extends BukkitBlockBehavior implements EntityBlock {
        LegacyBlock(BlockDefinition definition) { super(definition); }
        @Override public void initControllerId(int index) {}
        @Override public BlockEntityController createBlockEntityController(BlockEntity entity) {
            return new LegacyData(entity);
        }
    }

    private static final class LegacyData extends BlockEntityController {
        private CompoundTag saved = new CompoundTag();
        LegacyData(BlockEntity entity) { super(entity); }
        @Override public void loadCustomData(CompoundTag root) { saved = root; }
        @Override public void saveCustomData(CompoundTag root) {
            for (String name : new String[]{"cebotania:spreader", "cebotania:apothecary"}) {
                var data = saved.getCompound(name);
                if (data != null) root.put(name, data);
            }
        }
    }

    public static boolean migrate(Block block, ImmutableBlockState state, BlockEntity old) {
        var data = old == null ? null : old.controller.get(LegacyData.class, 0);
        if (data == null) return false;
        var id = state.owner().value().id();
        FurnitureController replacement;
        if (SpreaderController.isSpreader(id)) {
            var facing = state.get(state.<Direction>getProperty("facing"));
            replacement = SpreaderController.place(block.getLocation(), id, facing);
        } else if (ApothecaryController.isLegacy(id)) {
            var tag = data.saved.getCompound("cebotania:apothecary");
            boolean wet = id.value().endsWith("_water") || tag != null && tag.getByte("water") != 0;
            replacement = ApothecaryController.place(block.getLocation(), wet);
        } else return false;
        if (replacement == null) return false;
        try {
            replacement.loadCustomData(data.saved);
            replacement.furniture().setUnsaved();
            replacement.furniture().saveIfDirty();
            if (CraftEngineBlocks.remove(block, false)) return true;
        } catch (RuntimeException failure) {
            CraftEngineFurniture.remove(replacement.furniture(), false, false);
            throw failure;
        }
        CraftEngineFurniture.remove(replacement.furniture(), false, false);
        return false;
    }
}
