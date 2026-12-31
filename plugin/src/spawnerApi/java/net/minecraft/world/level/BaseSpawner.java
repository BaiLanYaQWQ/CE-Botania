package net.minecraft.world.level;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.random.WeightedList;

/** Signatures only. The running server supplies the implementation. */
public abstract class BaseSpawner {
    public int spawnDelay, minSpawnDelay, maxSpawnDelay, spawnCount, maxNearbyEntities, requiredPlayerRange, spawnRange;
    public WeightedList<SpawnData> spawnPotentials;
    public SpawnData nextSpawnData;
    public native boolean isNearPlayer(Level level, BlockPos pos);
    public native void serverTick(ServerLevel level, BlockPos pos);
    public abstract void broadcastEvent(Level level, BlockPos pos, int event);
    public native void setNextSpawnData(Level level, BlockPos pos, SpawnData data);
}
