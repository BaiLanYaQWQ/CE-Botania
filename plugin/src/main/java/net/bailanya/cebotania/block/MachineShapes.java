package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.BlockShape;
import net.momirealms.craftengine.core.block.DelegatingBlock;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy.BlockStateBaseProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.List;

public final class MachineShapes implements Listener {

    @EventHandler
    public void applyShapes(CraftEngineReloadEvent event) {
        var plate = CraftEngineBlocks.byId(Key.of("botania:incense_plate"));
        if (plate != null) {
            for (var variant : plate.variantProvider().states()) {
                var facing = variant.get(plate.getProperty("facing"));
                boolean alongZ = facing == net.momirealms.craftengine.core.util.Direction.EAST
                        || facing == net.momirealms.craftengine.core.util.Direction.WEST;
                applyVariant(variant, alongZ ? box(6, 0, 2, 10, 1, 14) : box(2, 0, 6, 14, 1, 10));
            }
        }
        applyShape("brewery", box(6, .8, 6, 10, 15.2, 10));
        applyShape("mana_pool", basin(8, 2));
        applyShape("fabulous_pool", basin(8, 2));
        applyShape("diluted_pool", basin(6, 1));
        applyShape("creative_pool", basin(10, 2));

        // Botania 1.20.x ManaSpreaderBlock uses the same inset cube for every bare spreader.
        Object spreader = box(2, 2, 2, 14, 14, 14);
        for (String id : List.of("mana_spreader", "elven_spreader", "gaia_spreader", "redstone_spreader")) {
            applyShape(id, spreader);
        }
    }

    private static void applyShape(String id, Object shape) {
        var definition = CraftEngineBlocks.byId(Key.of("botania", id));
        if (definition == null) {
            return;
        }
        for (var variant : definition.variantProvider().states()) {
            applyVariant(variant, shape);
        }
    }

    private static void applyVariant(net.momirealms.craftengine.core.block.ImmutableBlockState variant, Object shape) {
        Object state = variant.customBlockState().minecraftState();
        DelegatingBlock block = (DelegatingBlock) BlockStateUtils.getBlockOwner(state);
        var delegate = block.shapeDelegate();
        delegate.bindValue(withShape(shape, delegate.value()));
        // CraftEngine has already cached the carrier's collision by the time it fires this event.
        BlockStateBaseProxy.INSTANCE.initCache(state);
    }

    private static BlockShape withShape(Object shape, BlockShape original) {
        return new BlockShape() {
            @Override
            public Object getShape(Object block, Object[] args) {
                return shape;
            }

            @Override
            public Object getCollisionShape(Object block, Object[] args) {
                return shape;
            }

            @Override
            public Object getSupportShape(Object block, Object[] args) {
                return original.getSupportShape(block, args);
            }
        };
    }

    // Botania 1.20.x ManaPoolBlock uses the same thickness for the base and walls.
    private static Object basin(int height, int thickness) {
        int innerEnd = 16 - thickness;
        ShapesProxy shapes = ShapesProxy.INSTANCE;
        Object result = box(0, 0, 0, 16, thickness, 16);
        result = shapes.or(result, box(0, thickness, 0, thickness, height, 16));
        result = shapes.or(result, box(innerEnd, thickness, 0, 16, height, 16));
        result = shapes.or(result, box(thickness, thickness, 0, innerEnd, height, thickness));
        return shapes.or(result, box(thickness, thickness, innerEnd, innerEnd, height, 16));
    }

    private static Object box(double x0, double y0, double z0, double x1, double y1, double z1) {
        return ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(
                x0 / 16.0, y0 / 16.0, z0 / 16.0, x1 / 16.0, y1 / 16.0, z1 / 16.0));
    }
}
