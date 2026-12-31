package net.bailanya.cebotania.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.SpawnData;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import org.bukkit.block.Block;

/**
 * Only run on ticks that the real block would skip. Use the server's spawn checks, equipment,
 * weighted entries, events and mob caps. Never replace the spawner or change its activation range.
 */
final class ImbuedSpawner extends BaseSpawner {
    private BaseSpawner source;
    private boolean ran;

    boolean advance(Block cage) {
        var level = (ServerLevel) CraftWorldProxy.INSTANCE.getWorld(cage.getWorld());
        var pos = (BlockPos) LocationUtils.toBlockPos(cage.getX(), cage.getY(), cage.getZ());
        if (!level.isPositionEntityTicking(pos) || !level.isSpawnerBlockEnabled()
                || !(level.getBlockEntity(pos) instanceof SpawnerBlockEntity entity)) return false;
        var original = entity.getSpawner();
        if (original.isNearPlayer(level, pos) || original.spawnCount <= 0 || original.maxNearbyEntities <= 0) return false;

        minSpawnDelay = original.minSpawnDelay;
        maxSpawnDelay = original.maxSpawnDelay;
        spawnCount = original.spawnCount;
        maxNearbyEntities = original.maxNearbyEntities;
        requiredPlayerRange = original.requiredPlayerRange;
        spawnRange = original.spawnRange;
        nextSpawnData = original.nextSpawnData;
        spawnPotentials = original.spawnPotentials;
        int before = spawnDelay = original.spawnDelay;
        ran = false;
        source = original;
        try {
            serverTick(level, pos);
            // Respect changes made by spawn event handlers.
            if (original.spawnDelay == before) original.spawnDelay = spawnDelay;
            return ran;
        } finally {
            source = null;
        }
    }

    @Override public boolean isNearPlayer(Level level, BlockPos pos) {
        // Paper may skip the whole tick according to its mob-spawner tick rate.
        ran = true;
        return true;
    }

    @Override public void broadcastEvent(Level level, BlockPos pos, int event) {
        source.broadcastEvent(level, pos, event);
    }

    @Override public void setNextSpawnData(Level level, BlockPos pos, SpawnData data) {
        super.setNextSpawnData(level, pos, data);
        source.setNextSpawnData(level, pos, data);
    }
}
