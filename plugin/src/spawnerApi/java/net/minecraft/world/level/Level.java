package net.minecraft.world.level;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

public abstract class Level {
    public abstract BlockEntity getBlockEntity(BlockPos pos);
}
