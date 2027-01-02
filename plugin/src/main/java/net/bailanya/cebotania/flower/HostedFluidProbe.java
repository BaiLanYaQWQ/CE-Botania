package net.bailanya.cebotania.flower;

import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import org.bukkit.World;
import org.bukkit.block.Block;

/** 通过核心接口核实生物群系降雨类型和流体源是否可再生，失败由调用方回退。 */
final class HostedFluidProbe {
    private HostedFluidProbe() {}

    private static Object serverLevel(World world) throws Exception {
        return world.getClass().getMethod("getHandle").invoke(world);
    }

    static boolean precipitationIsRain(World world, int x, int y, int z) throws Exception {
        Object level = serverLevel(world);
        Class<?> blockPos = Class.forName("net.minecraft.core.BlockPos");
        Object pos = LocationUtils.toBlockPos(x, y, z);
        Object holder = level.getClass().getMethod("getBiome", blockPos).invoke(level, pos);
        Object biome = Class.forName("net.minecraft.core.Holder").getMethod("value").invoke(holder);
        Object precipitation;
        try {
            precipitation = biome.getClass().getMethod("getPrecipitationAt", blockPos, int.class)
                    .invoke(biome, pos, world.getSeaLevel());
        } catch (NoSuchMethodException missing) {
            precipitation = biome.getClass().getMethod("getPrecipitationAt", blockPos).invoke(biome, pos);
        }
        return "RAIN".equals(String.valueOf(precipitation));
    }

    static boolean wouldRemainSource(Block source) throws Exception {
        Object level = serverLevel(source.getWorld());
        Class<?> blockPos = Class.forName("net.minecraft.core.BlockPos");
        Object pos = LocationUtils.toBlockPos(source.getX(), source.getY(), source.getZ());
        Object fluidState = level.getClass().getMethod("getFluidState", blockPos).invoke(level, pos);
        Object fluid = fluidState.getClass().getMethod("getType").invoke(fluidState);
        Object state = BlockStateUtils.blockDataToBlockState(source.getBlockData());
        var method = Class.forName("net.minecraft.world.level.material.FlowingFluid")
                .getDeclaredMethod("getNewLiquid", Class.forName("net.minecraft.server.level.ServerLevel"), blockPos,
                        Class.forName("net.minecraft.world.level.block.state.BlockState"));
        method.setAccessible(true);
        Object result = method.invoke(fluid, level, pos, state);
        return (Boolean) result.getClass().getMethod("isSource").invoke(result);
    }
}
