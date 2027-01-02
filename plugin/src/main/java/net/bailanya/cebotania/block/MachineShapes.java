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

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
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
        // The furniture supplies client movement. Items and mobs need exact server geometry.
        for (String drum : List.of("drum_wild", "drum_canopy", "drum_gathering")) {
            applyShape(drum, box(3, 1, 3, 13, 15, 13));
        }
        applyShape("forest_eye", box(4, 4, 4, 12, 12, 12));
        applyShape("spawner_claw", box(2, 0, 2, 14, 2, 14));
        applyShape("brewery", box(6, .8, 6, 10, 15.2, 10));
        applyShape("tiny_planet_block", box(3, 3, 3, 13, 13, 13));
        applyShape("spark_changer", box(0, 0, 0, 16, 3, 16));
        var pump = CraftEngineBlocks.byId(Key.of("botania:pump"));
        if (pump != null) {
            for (var variant : pump.variantProvider().states()) {
                var facing = variant.get(variant.<net.momirealms.craftengine.core.util.Direction>getProperty("facing"));
                boolean alongX = facing == net.momirealms.craftengine.core.util.Direction.EAST
                        || facing == net.momirealms.craftengine.core.util.Direction.WEST;
                applyVariant(variant, alongX ? box(0, 0, 4, 16, 8, 12) : box(4, 0, 0, 12, 8, 16));
            }
        }
        applyShape("runic_altar", ShapesProxy.INSTANCE.or(box(2, 0, 2, 14, 6, 14), box(0, 6, 0, 16, 12, 16)));
        for (String id : List.of("hourglass", "avatar", "animated_torch")) {
            var device = CraftEngineBlocks.byId(Key.of("botania", id));
            if (device == null) continue;
            for (var variant : device.variantProvider().states()) {
                Object outline = switch (id) {
                    case "hourglass" -> box(4, 0, 4, 12, 18.4, 12);
                    case "animated_torch" -> box(0, 0, 0, 16, 6, 16);
                    default -> switch (variant.get(variant.<net.momirealms.craftengine.core.util.Direction>getProperty("facing"))) {
                        case EAST, WEST -> box(5, 0, 3.5, 11, 17, 12.5);
                        default -> box(3.5, 0, 5, 12.5, 17, 11);
                    };
                };
                applyVariant(variant, outline);
            }
        }
        applyShape("mana_pool", basin(8, 2));
        applyShape("fabulous_pool", basin(8, 2));
        applyShape("diluted_pool", basin(6, 1));
        applyShape("creative_pool", basin(10, 2));

        // 花药台的台面中央留空，投入物可落到盆底。
        Object basin = ShapesProxy.INSTANCE.or(box(2, 0, 2, 14, 2, 14), box(4, 2, 4, 12, 11, 12));
        basin = ShapesProxy.INSTANCE.or(basin, box(2, 11, 2, 14, 12, 14));
        for (int edge : new int[]{2, 13}) {
            basin = ShapesProxy.INSTANCE.or(basin, box(edge, 12, 2, edge + 1, 16, 14));
            basin = ShapesProxy.INSTANCE.or(basin, box(3, 12, edge, 13, 16, edge + 1));
        }
        applyShape("apothecary_default", basin);
        applyShape("apothecary_default_water", basin);

        // 四种裸发射器均向内缩进两像素。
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
        var original = delegate.value();
        delegate.bindValue(new MachineShape(shape,
                original instanceof MachineShape previous ? previous.original() : original));
        // CraftEngine has already cached the carrier's collision by the time it fires this event.
        BlockStateBaseProxy.INSTANCE.initCache(state);
    }

    private record MachineShape(Object shape, BlockShape original) implements BlockShape {
        @Override
        public Object getShape(Object block, Object state, Object level, Object pos, Object context) {
            return shape;
        }

        @Override
        public Object getCollisionShape(Object block, Object state, Object level, Object pos, Object context) {
            return shape;
        }

        @Override
        public Object getSupportShape(Object block, Object state, Object level, Object pos) {
            return original.getSupportShape(block, state, level, pos);
        }

        // CE 26.9.2 dispatches these three methods with an argument array.
        public Object getShape(Object block, Object[] args) {
            return shape;
        }

        public Object getCollisionShape(Object block, Object[] args) {
            return shape;
        }

        public Object getSupportShape(Object block, Object[] args) throws Throwable {
            return LegacySupport.GET_SUPPORT_SHAPE.invokeExact(original, block, args);
        }
    }

    // Resolve the old descriptor only when a legacy server actually calls it.
    private static final class LegacySupport {
        static final MethodHandle GET_SUPPORT_SHAPE;

        static {
            try {
                GET_SUPPORT_SHAPE = MethodHandles.publicLookup().findVirtual(BlockShape.class, "getSupportShape",
                        MethodType.methodType(Object.class, Object.class, Object[].class));
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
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
