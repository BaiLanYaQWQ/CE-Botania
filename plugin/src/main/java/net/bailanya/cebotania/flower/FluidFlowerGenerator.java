package net.bailanya.cebotania.flower;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.GameEvent;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Levelled;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 水绣球与炽玫瑰共用的流体产魔逻辑，对应上游 FluidGeneratorBlockEntity 和 HydroangeasBlockEntity。
 * 同层 3×3 随机寻找流体源，可再生源保留、不可再生源取走。
 */
public final class FluidFlowerGenerator {
    public enum Kind { WATER, LAVA }

    private static final BlockFace[] HORIZONTAL = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
    private static final int WATER_BURN = 40;
    private static final int LAVA_BURN = 600;
    private static final int LAVA_COOLDOWN = 6000;
    private static final int WATER_CAPACITY = 150;
    private static final int LAVA_CAPACITY = 750;
    private static final int DECAY_TIME = 72000;
    private final Kind kind;
    private int burnTime;
    private int cooldown;
    private int passiveDecay;
    private boolean dirty;

    public FluidFlowerGenerator(Kind kind) {
        this.kind = kind;
    }

    public long tick(Block flower, long gameTime, long mana, long capacity) {
        dirty = false;
        long produced = 0;
        if (burnTime > 0) {
            if (kind == Kind.LAVA || shouldHydroGenerate(flower, gameTime)) produced = kind == Kind.LAVA ? 45 : 1;
            burnTime--;
            dirty = true;
        } else {
            if (cooldown > 0) {
                cooldown--;
                dirty = true;
            }
            if (mana < capacity) {
                Block source = findSource(flower);
                if (source != null) {
                    if (cooldown == 0) {
                        int base = kind == Kind.LAVA ? LAVA_BURN : WATER_BURN;
                        burnTime += base + ThreadLocalRandom.current().nextInt(2)
                                - ThreadLocalRandom.current().nextInt(2);
                    }
                    cooldown = kind == Kind.LAVA ? LAVA_COOLDOWN : 0;
                    consume(flower, source);
                    dirty = true;
                }
            }
        }
        if (kind == Kind.WATER && ++passiveDecay > DECAY_TIME) decay(flower);
        return produced;
    }

    private boolean shouldHydroGenerate(Block flower, long gameTime) {
        int interval = isRainingAt(flower) ? 2 : 3;
        return (gameTime + FlowerLogic.seedAt(flower.getX(), flower.getY(), flower.getZ()))
                % interval == 0;
    }

    private static boolean isRainingAt(Block flower) {
        World world = flower.getWorld();
        if (!(world.hasStorm() || world.isThundering())) return false;
        try {
            return HostedFluidProbe.precipitationIsRain(world, flower.getX(), flower.getY(), flower.getZ());
        } catch (Throwable ignored) {
            return world.getTemperature(flower.getX(), flower.getY(), flower.getZ()) >= 0.15;
        }
    }

    private Block findSource(Block flower) {
        Material fluid = kind == Kind.LAVA ? Material.LAVA : Material.WATER;
        List<int[]> offsets = new ArrayList<>(9);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) offsets.add(new int[]{x, z});
        Collections.shuffle(offsets);
        World world = flower.getWorld();
        for (int[] off : offsets) {
            int x = flower.getX() + off[0], z = flower.getZ() + off[1];
            if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
            Block candidate = world.getBlockAt(x, flower.getY(), z);
            if (candidate.getType() != fluid) continue;
            if (candidate.getBlockData() instanceof Levelled levelled && levelled.getLevel() == 0) return candidate;
        }
        return null;
    }

    private void consume(Block flower, Block source) {
        World world = flower.getWorld();
        if (!isRenewable(source)) {
            source.setType(Material.AIR, true);
            world.sendGameEvent(null, GameEvent.FLUID_PICKUP, source.getLocation().add(.5, .5, .5).toVector());
        }
        world.playSound(flower.getLocation().add(.5, .5, .5), Sound.ENTITY_GENERIC_DRINK, SoundCategory.BLOCKS,
                .01f, ThreadLocalRandom.current().nextFloat(.5f, 1f));
    }

    public static boolean isRenewableSource(Block source) {
        try {
            return HostedFluidProbe.wouldRemainSource(source);
        } catch (Throwable ignored) {
            return fallbackRenewable(source);
        }
    }

    private boolean isRenewable(Block source) {
        try {
            return HostedFluidProbe.wouldRemainSource(source);
        } catch (Throwable ignored) {
            return fallbackRenewable(source);
        }
    }

    private static boolean fallbackRenewable(Block source) {
        int neighbours = 0;
        for (BlockFace face : HORIZONTAL) {
            Block next = source.getRelative(face);
            if (next.getType() == source.getType() && next.getBlockData() instanceof Levelled level
                    && level.getLevel() == 0) neighbours++;
        }
        if (neighbours < 2) return false;
        if (source.getType() == Material.LAVA && source.getWorld().getEnvironment() != org.bukkit.World.Environment.NETHER)
            return false;
        Block below = source.getRelative(BlockFace.DOWN);
        return below.getType().isSolid() || below.getType() == source.getType();
    }

    private static void decay(Block flower) {
        Material below = flower.getRelative(BlockFace.DOWN).getType();
        CraftEngineBlocks.remove(flower, false);
        if (Tag.SUPPORTS_DRY_VEGETATION.isTagged(below)) flower.setType(Material.DEAD_BUSH, false);
    }

    public boolean active() { return burnTime > 0 || cooldown > 0; }
    public boolean burning() { return burnTime > 0; }
    public boolean dirty() { return dirty; }
    public int burnTime() { return burnTime; }
    public int cooldown() { return cooldown; }
    public int passiveDecay() { return passiveDecay; }

    public void save(CompoundTag tag) {
        String prefix = kind == Kind.LAVA ? "lava" : "water";
        tag.putInt(prefix + "Burn", burnTime);
        tag.putInt(prefix + "Cooldown", cooldown);
        if (kind == Kind.WATER) tag.putInt("waterDecay", passiveDecay);
    }

    public void load(CompoundTag tag) {
        String prefix = kind == Kind.LAVA ? "lava" : "water";
        if (kind == Kind.LAVA) {
            burnTime = Math.max(0, tag.getInt("lavaBurn", 0));
            cooldown = Math.max(0, tag.getInt("lavaCooldown", 0));
        } else {
            burnTime = Math.max(0, tag.getInt("waterBurn", 0));
            cooldown = 0;
            passiveDecay = Math.max(0, tag.getInt("waterDecay", 0));
        }
    }
}
