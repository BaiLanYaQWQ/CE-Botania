package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.block.Block;

/** 泵的朝向指向魔力来源，红石供电时停机。 */
public final class ManaPumpBehavior extends WaterloggedBlockBehavior implements EntityBlock {
    public static final Key KEY = Key.of("botania:pump");
    private int index;

    private ManaPumpBehavior(BlockDefinition block, Property<Boolean> wet) {
        super(block, wet);
    }

    public static BlockBehaviorFactory<ManaPumpBehavior> factory() {
        return (block, section) -> new ManaPumpBehavior(block,
                BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class));
    }

    static boolean powered(Block block) {
        return block.isBlockIndirectlyPowered() || block.isBlockPowered();
    }

    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var placed = super.updateStateForPlacement(context, state);
        if (placed == null) return null;
        var pos = context.getClickedPos();
        var block = Platform.bukkit(context.getLevel()).getBlockAt(pos.x(), pos.y(), pos.z());
        placed = ImmutableBlockState.with(placed, placed.<Direction>getProperty("facing"), context.getHorizontalDirection().opposite());
        return ImmutableBlockState.with(placed, placed.<Boolean>getProperty("powered"), powered(block));
    }

    @Override public void initControllerId(int index) { this.index = index; }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new ManaPumpController(entity);
    }

    private ManaPumpController controller(Object[] args) {
        var world = BukkitAdaptor.adapt(LevelProxy.INSTANCE.getWorld(args[1])).storageWorld();
        if (world == null) return null;
        var entity = world.getBlockEntityAtIfLoaded(LocationUtils.fromBlockPos(args[2]), false);
        return entity == null || entity.controller == null ? null : entity.controller.getAt(ManaPumpController.class, index);
    }

    @Override public void neighborChanged(Object block, Object[] args) {
        var pump = controller(args);
        if (pump != null) pump.refreshPower();
    }

    @Override public boolean hasAnalogOutputSignal(Object block, Object[] args) { return true; }
    @Override public int getAnalogOutputSignal(Object block, Object[] args) {
        var pump = controller(args);
        return pump == null ? 0 : pump.comparatorSignal();
    }
}
