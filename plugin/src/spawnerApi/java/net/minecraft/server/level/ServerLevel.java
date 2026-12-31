package net.minecraft.server.level;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

public abstract class ServerLevel extends Level {
    public abstract boolean isPositionEntityTicking(BlockPos pos);
    public abstract boolean isSpawnerBlockEnabled();
}
