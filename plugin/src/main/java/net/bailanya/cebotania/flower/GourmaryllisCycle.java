package net.bailanya.cebotania.flower;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.FoodProperties;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.GameEvent;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * 彼方兰：按食物营养值、连续种类连击和重复次数计算消化时间与魔力，对应上游 GourmaryllisBlockEntity。
 */
public final class GourmaryllisCycle {
    public static final int CAPACITY = 18144;
    private static final double[] STREAK_MULTIPLIERS = {0, 1, 1.3, 1.5, 1.6, 1.7, 1.75, 1.8};
    private static final int MAX_FOOD_VALUE = 12;
    private static final int FOOD_COOLDOWN_FACTOR = 10;
    private static final int FOOD_MANA_FACTOR = 70;
    private int cooldown;
    private int digestingMana;
    private final Deque<ItemStack> lastFoods = new ArrayDeque<>();
    private int streakLength = -1;
    private int lastFoodCount;
    private boolean dirty;

    public long tick(Block flower, long gameTime, long mana, long capacity) {
        dirty = false;
        long produced = 0;
        World world = flower.getWorld();
        if (cooldown > -1) {
            cooldown--;
            dirty = true;
        }
        if (digestingMana != 0) {
            int munchInterval = 2 + 2 * lastFoodCount;
            if (cooldown == 0) {
                produced += digestingMana;
                digestingMana = 0;
                float pitch = (float) Math.pow(2.0, (streakLength == 0 ? -lastFoodCount : streakLength) / 12.0);
                world.playSound(flower.getLocation().add(.5, .5, .5), Sound.ENTITY_PLAYER_BURP,
                        SoundCategory.BLOCKS, 1f, pitch);
                world.sendGameEvent(null, GameEvent.BLOCK_DEACTIVATE, flower.getLocation().add(.5, .5, .5).toVector());
                dirty = true;
            } else if (cooldown > 0 && cooldown % munchInterval == 0) {
                world.playSound(flower.getLocation().add(.5, .5, .5), Sound.ENTITY_GENERIC_EAT,
                        SoundCategory.BLOCKS, .5f, 1f);
                ItemStack last = lastFoods.peekFirst();
                if (last != null) {
                    world.spawnParticle(Particle.ITEM, flower.getLocation().add(.5, .6, .5),
                            10, .1, .1, .1, .03, last);
                }
            }
        }

        int delay = FurnaceFuel.modulatedDelay(flower);
        var center = flower.getLocation().add(.5, .5, .5);
        for (Item item : world.getNearbyEntitiesByType(Item.class, center, 1.5)) {
            if (!item.isValid() || item.getTicksLived() <= delay || !FlowerLogic.available(item, delay)) continue;
            ItemStack stack = item.getItemStack();
            if (stack == null || stack.isEmpty() || stack.getData(DataComponentTypes.FOOD) == null) continue;
            world.sendGameEvent(null, GameEvent.EAT, item.getLocation().toVector());
            if (cooldown <= 0) {
                streakLength = Math.min(streakLength + 1, processFood(stack));
                int val = getFoodValue(stack);
                digestingMana = getDigestingMana(val, getMultiplierForStreak(streakLength));
                cooldown = getCooldown(val);
                world.playSound(item.getLocation(), Sound.ENTITY_GENERIC_EAT, SoundCategory.NEUTRAL, .2f, .6f);
                world.sendGameEvent(null, GameEvent.BLOCK_ACTIVATE, flower.getLocation().add(.5, .5, .5).toVector());
            }
            item.remove();
            dirty = true;
        }
        return produced;
    }

    private int processFood(ItemStack food) {
        ItemStack newest = food.clone();
        newest.setAmount(1);
        int index = 0;
        for (var it = lastFoods.iterator(); it.hasNext(); index++) {
            ItemStack streakFood = it.next();
            if (sameFood(streakFood, newest)) {
                it.remove();
                lastFoods.addFirst(streakFood);
                return index;
            }
        }
        lastFoods.addFirst(newest);
        if (lastFoods.size() >= getMaxStreak()) lastFoods.removeLast();
        return getMaxStreak();
    }

    private static int getMaxStreak() {
        return STREAK_MULTIPLIERS.length - 1;
    }

    /** 上游只比较物品类型与 relevants 组件（FOOD、SUSPICIOUS_STEW_EFFECTS），忽略名称等无关组件。 */
    private static boolean sameFood(ItemStack a, ItemStack b) {
        if (a.getType() != b.getType()) return false;
        FoodProperties fa = a.getData(DataComponentTypes.FOOD);
        FoodProperties fb = b.getData(DataComponentTypes.FOOD);
        if (fa == null || fb == null) return fa == fb;
        if (fa.nutrition() != fb.nutrition() || Float.compare(fa.saturation(), fb.saturation()) != 0
                || fa.canAlwaysEat() != fb.canAlwaysEat()) return false;
        var sa = a.getData(DataComponentTypes.SUSPICIOUS_STEW_EFFECTS);
        var sb = b.getData(DataComponentTypes.SUSPICIOUS_STEW_EFFECTS);
        if (sa == null || sb == null) return sa == sb;
        if (sa.effects().size() != sb.effects().size()) return false;
        for (int i = 0; i < sa.effects().size(); i++) {
            var ea = sa.effects().get(i);
            var eb = sb.effects().get(i);
            if (!java.util.Objects.equals(ea.effect(), eb.effect()) || ea.duration() != eb.duration()) return false;
        }
        return true;
    }

    private double getMultiplierForStreak(int index) {
        if (index == 0) return 1.0 / (++lastFoodCount);
        lastFoodCount = 1;
        return STREAK_MULTIPLIERS[index];
    }

    private static int getCooldown(int foodValue) {
        return Math.max(1, foodValue * FOOD_COOLDOWN_FACTOR);
    }

    private static int getDigestingMana(int foodValue, double streakFactor) {
        return Math.max(1, (int) (foodValue * foodValue * FOOD_MANA_FACTOR * streakFactor));
    }

    private static int getFoodValue(ItemStack stack) {
        FoodProperties food = stack.getData(DataComponentTypes.FOOD);
        int nutrition = food != null ? food.nutrition() : 0;
        return Math.min(MAX_FOOD_VALUE, nutrition);
    }

    public boolean active() { return cooldown > -1 || digestingMana != 0; }
    public boolean dirty() { return dirty; }
    public int cooldown() { return cooldown; }
    public int digestingMana() { return digestingMana; }
    public int streakLength() { return streakLength; }
    public int lastFoodCount() { return lastFoodCount; }

    public void save(CompoundTag tag) {
        tag.putInt("gourCooldown", cooldown);
        tag.putInt("gourDigesting", digestingMana);
        tag.putInt("gourLastCount", lastFoodCount);
        tag.putInt("gourStreak", streakLength);
        if (!lastFoods.isEmpty()) tag.putByteArray("gourFoods", ItemStack.serializeItemsAsBytes(lastFoods));
    }

    public void load(CompoundTag tag) {
        cooldown = tag.getInt("gourCooldown", 0);
        digestingMana = tag.getInt("gourDigesting", 0);
        lastFoodCount = tag.getInt("gourLastCount", 0);
        streakLength = tag.getInt("gourStreak", -1);
        lastFoods.clear();
        byte[] data = tag.getByteArray("gourFoods", new byte[0]);
        if (data.length > 0) {
            try {
                for (ItemStack stack : ItemStack.deserializeItemsFromBytes(data)) lastFoods.addLast(stack);
            } catch (RuntimeException ignored) {
                lastFoods.clear();
            }
        }
    }
}
