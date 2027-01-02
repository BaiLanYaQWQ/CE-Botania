package net.bailanya.cebotania.flower;

import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

/**
 * 火红莲：每 2 刻产 3 魔力，容量 300。烧尽后冷却 40 刻，满魔仍消耗当前燃时但不再拾取新燃料。
 */
public final class EndoflameCycle {
    private static final int FUEL_CAP = 32000;
    private static final int COOLDOWN_TIME = 40;
    private int burnTime;
    private int cooldownTime;
    private boolean dirty;

    public long tick(Block flower, long gameTime, long mana, long capacity) {
        dirty = false;
        if (cooldownTime > 0) {
            cooldownTime--;
            dirty = true;
        } else if (burnTime > 0) {
            burnTime--;
            dirty = true;
            if (burnTime <= 0) cooldownTime = COOLDOWN_TIME;
        }
        if (burnTime > 0) {
            return shouldUpdate(flower, gameTime) ? 3 : 0;
        }
        if (cooldownTime > 0) return 0;
        if (mana >= capacity) return 0;

        // inflateBoxAround(pos, 3) 对应中心半径 3.5 的 7×7×7 范围。
        Item item = FlowerLogic.findFuelItem(flower.getWorld(), flower, 3.5);
        if (item == null) return 0;
        ItemStack stack = item.getItemStack();
        int burn = FurnaceFuel.burnTime(stack);
        if (burn <= 0) return 0;
        burnTime = Math.min(FUEL_CAP, burn) / 2;
        dirty = true;
        World world = flower.getWorld();
        world.spawnParticle(Particle.LARGE_SMOKE, item.getLocation().add(0, .1, 0), 1, 0, 0, 0, 0);
        world.spawnParticle(Particle.FLAME, item.getLocation(), 1, 0, 0, 0, 0);
        if (stack.getAmount() <= 1) item.remove();
        else {
            stack.setAmount(stack.getAmount() - 1);
            item.setItemStack(stack);
        }
        return 0;
    }

    private static boolean shouldUpdate(Block flower, long gameTime) {
        return (gameTime + FlowerLogic.seedAt(flower.getX(), flower.getY(), flower.getZ())) % 2 == 0;
    }

    public boolean active() { return burnTime > 0 || cooldownTime > 0; }
    public boolean burning() { return burnTime > 0; }
    public boolean dirty() { return dirty; }
    public int burnTime() { return burnTime; }
    public int cooldownTime() { return cooldownTime; }

    public void save(CompoundTag tag) {
        tag.putInt("endoBurn", burnTime);
        tag.putInt("endoCooldown", cooldownTime);
    }

    public void load(CompoundTag tag) {
        burnTime = Math.max(0, tag.getInt("endoBurn", tag.getInt("burn", 0)));
        cooldownTime = Math.max(0, tag.getInt("endoCooldown", 0));
    }
}
