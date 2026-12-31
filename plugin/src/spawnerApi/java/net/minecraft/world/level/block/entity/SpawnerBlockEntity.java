package net.minecraft.world.level.block.entity;

import net.minecraft.world.level.BaseSpawner;

public abstract class SpawnerBlockEntity extends BlockEntity {
    public abstract BaseSpawner getSpawner();
}
