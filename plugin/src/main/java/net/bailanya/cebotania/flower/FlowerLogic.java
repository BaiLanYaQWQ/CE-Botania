package net.bailanya.cebotania.flower;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

import java.util.EnumSet;
import java.util.Set;

/**
 * 产魔花的环境判定与产出。
 *
 * <p>上游每种花是一个 {@code *BlockEntity}，在自己的 tick 里判断"我现在能不能产魔"。
 * 这里把判定抽成按 {@link FlowerType#logic} 分派的纯函数：不持有状态，
 * 只回答"这一跳该不该产、产多少"。花自己的缓冲与节流在控制器里。</p>
 */
public final class FlowerLogic {

    private static final BlockFace[] SIDES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST,
            BlockFace.UP, BlockFace.DOWN
    };

    /** 食物（美食花只认能吃的）。 */
    private static final Set<Material> FOODS = EnumSet.of(
            Material.APPLE, Material.BREAD, Material.COOKED_BEEF, Material.COOKED_PORKCHOP,
            Material.COOKED_CHICKEN, Material.COOKED_MUTTON, Material.GOLDEN_APPLE,
            Material.CARROT, Material.POTATO, Material.BEETROOT, Material.MELON_SLICE,
            Material.SWEET_BERRIES, Material.BAKED_POTATO, Material.COOKIE, Material.CAKE
    );

    private static final org.bukkit.NamespacedKey CRATE_START =
            new org.bukkit.NamespacedKey("cebotania", "crate_start");

    /** Only flowers use this lifetime. Players and vanilla hoppers can still collect the item. */
    public static void fromCrate(Item item, boolean powered) {
        item.getPersistentDataContainer().set(CRATE_START, org.bukkit.persistence.PersistentDataType.LONG,
                item.getWorld().getGameTime() + (powered ? 200 : 0));
    }

    static boolean available(Item item, int delay) {
        Long start = item.getPersistentDataContainer().get(CRATE_START, org.bukkit.persistence.PersistentDataType.LONG);
        return start == null || item.getWorld().getGameTime() - start > delay;
    }

    private FlowerLogic() {
    }

    /** 与 SpecialFlowerBlockEntity 相同的 48 位位置相位，用于世界时间错峰。 */
    public static long seedAt(int x, int y, int z) {
        long n = (long) (x * 3129871) ^ z * 116129781L ^ y;
        return (n * n * 42317861L + n * 11L) >>> 16;
    }

    /** 附近有没有可按原版熔炉燃料消耗的掉落物；物品需在世界上待够 60 tick。 */
    public static Item findFuelItem(World world, Block self, double radius) {
        var center = center(self);
        int delay = 59 + FurnaceFuel.modulatedDelay(self);
        for (Entity entity : world.getNearbyEntities(center, radius, radius, radius)) {
            if (entity instanceof Item item && item.isValid() && available(item, 59)) {
                if (item.getTicksLived() <= delay) continue;
                ItemStack stack = item.getItemStack();
                if (stack != null && !stack.isEmpty()
                        && !FurnaceFuel.isIgnoredByEndoflame(stack)
                        && !FurnaceFuel.hasCraftingRemainder(stack)
                        && FurnaceFuel.burnTime(stack) > 0) {
                    return item;
                }
            }
        }
        return null;
    }

    /**
     * 这一跳的产出量（已经扣掉"环境不满足"的情况，返回 0 表示没有）。
     *
     * @param consumed 本次判定消耗掉的东西（掉落物/方块），由调用方决定是否真的清掉
     */
    public static long generate(World world, Block self, String logic, FlowerType type,
                                Consumed consumed) {
        if (world == null || self == null) {
            return 0;
        }
        return switch (logic) {
            case "water" -> nearBlock(self, Material.WATER) ? type.manaPerAction : 0;
            // 燃料不在这一层结算：FlowerController 会接管"持续燃烧"，
            // 这里只负责告诉它"附近有可燃物可以吃"。
            case "fuel" -> 0;
            case "xp" -> absorbExperience(world, self, type.manaPerAction);
            default -> 0;
        };
    }

    private static long absorbExperience(World world, Block self, long manaPerPoint) {
        var nearby = world.getNearbyEntities(center(self), 1.5, 1.5, 1.5);
        for (var entity : nearby) {
            if (!(entity instanceof ExperienceOrb orb) || !orb.isValid() || orb.getCount() <= 0) continue;
            int value = orb.getExperience();
            if (value <= 0) continue;
            // 合并后的经验球按份吸收，每刻只用其中一份。
            if (orb.getCount() == 1) orb.remove();
            else orb.setCount(orb.getCount() - 1);
            return manaPerPoint * value;
        }
        if (disenchantItem(world, self)) return 0;

        var random = java.util.concurrent.ThreadLocalRandom.current();
        Player selected = null;
        int eligible = 0;
        for (var entity : nearby) {
            if (!(entity instanceof Player player) || !player.isValid() || player.isDead()
                    || player.getGameMode() == org.bukkit.GameMode.SPECTATOR) continue;
            if (player.getExpCooldown() < 10) player.setExpCooldown(10);
            // 命令设置等级后累计经验可以仍为零，按等级和当前经验条选人。
            if ((player.getLevel() > 0 || player.getExp() > 0) && random.nextInt(++eligible) == 0) selected = player;
        }
        if (selected == null) return 0;
        int points = selected.getLevel() > 0 && random.nextBoolean() ? 3 : 1;
        var at = selected.getLocation().add(0, selected.getEyeHeight() * .5, 0);
        var orb = world.spawn(at, ExperienceOrb.class, xp -> xp.setExperience(points));
        if (orb.isValid()) selected.giveExp(-points, false);
        // 抽出的经验留到下一刻由花吸收，避免重复计入魔力。
        return 0;
    }

    /** 优先于抽取玩家经验：把掉落附魔物品的非诅咒魔咒转为经验球，保留诅咒和维修惩罚。 */
    private static boolean disenchantItem(World world, Block self) {
        for (var entity : world.getNearbyEntities(center(self), 1.5, 1.5, 1.5)) {
            if (!(entity instanceof Item item) || !item.isValid()) continue;
            ItemStack stack = item.getItemStack();
            if (stack == null || stack.isEmpty()) continue;
            var enchants = allEnchantments(stack);
            if (enchants.isEmpty()) continue;
            int xp = 0;
            for (var entry : enchants.entrySet()) {
                if (!entry.getKey().isCursed()) xp += entry.getKey().getMinModifiedCost(entry.getValue());
            }
            if (xp <= 0) continue;
            ItemStack remain = stack.clone();
            remain.setAmount(1);
            for (var enchant : new java.util.ArrayList<>(remain.getEnchantments().keySet())) {
                if (!enchant.isCursed()) remain.removeEnchantment(enchant);
            }
            if (remain.getType() == Material.ENCHANTED_BOOK) {
                var stored = remain.getData(io.papermc.paper.datacomponent.DataComponentTypes.STORED_ENCHANTMENTS);
                java.util.Map<Enchantment, Integer> kept = new java.util.LinkedHashMap<>();
                if (stored != null) {
                    for (var entry : stored.enchantments().entrySet()) {
                        if (entry.getKey().isCursed()) kept.put(entry.getKey(), entry.getValue());
                    }
                }
                if (kept.isEmpty()) {
                    remain = new ItemStack(Material.BOOK, 1);
                } else {
                    remain.setData(io.papermc.paper.datacomponent.DataComponentTypes.STORED_ENCHANTMENTS,
                            io.papermc.paper.datacomponent.item.ItemEnchantments.itemEnchantments(kept));
                }
            }
            int repairCost = 0;
            for (int i = 0; i < allEnchantments(remain).size(); i++) {
                repairCost = (int) Math.min(repairCost * 2L + 1L, Integer.MAX_VALUE);
            }
            remain.setData(io.papermc.paper.datacomponent.DataComponentTypes.REPAIR_COST, repairCost);
            var location = item.getLocation();
            var velocity = item.getVelocity();
            if (stack.getAmount() <= 1) item.remove();
            else {
                stack.setAmount(stack.getAmount() - 1);
                item.setItemStack(stack);
            }
            var replacement = world.dropItem(location, remain);
            replacement.setVelocity(velocity);
            world.playSound(center(self), org.bukkit.Sound.BLOCK_GRINDSTONE_USE,
                    org.bukkit.SoundCategory.BLOCKS, 1f,
                    .9f + java.util.concurrent.ThreadLocalRandom.current().nextFloat() * .1f);
            var orbAt = location.clone().add(0, .2, 0);
            final int orbValue = xp;
            world.spawn(orbAt, ExperienceOrb.class, orb -> orb.setExperience(orbValue));
            return true;
        }
        return false;
    }

    /** 附魔书把魔咒存在 stored_enchantments 组件，普通物品在 enchantments 组件。 */
    private static java.util.Map<Enchantment, Integer> allEnchantments(ItemStack stack) {
        java.util.Map<Enchantment, Integer> result = new java.util.LinkedHashMap<>();
        var regular = stack.getData(io.papermc.paper.datacomponent.DataComponentTypes.ENCHANTMENTS);
        if (regular != null) result.putAll(regular.enchantments());
        var stored = stack.getData(io.papermc.paper.datacomponent.DataComponentTypes.STORED_ENCHANTMENTS);
        if (stored != null) result.putAll(stored.enchantments());
        return result;
    }

    private static Location center(Block block) {
        return block.getLocation().add(0.5, 0.5, 0.5);
    }

    private static boolean nearBlock(Block self, Material material) {
        for (BlockFace face : SIDES) {
            if (self.getRelative(face).getType() == material) {
                return true;
            }
        }
        return false;
    }

    /** 一次判定里被"吃掉"的东西，由调用方真正移除。 */
    public static final class Consumed {
        public Entity entity;
        public Block block;

        public boolean any() {
            return this.entity != null || this.block != null;
        }

        public void clear() {
            if (this.entity != null && this.entity.isValid()) {
                this.entity.remove();
            }
            if (this.block != null && this.block.getType() != Material.AIR) {
                this.block.setType(Material.AIR);
            }
        }
    }
}
