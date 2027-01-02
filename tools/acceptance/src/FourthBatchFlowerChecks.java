package acceptance;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.bailanya.cebotania.block.FlowerController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockHitResult;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

import java.util.List;

final class FourthBatchFlowerChecks {
    private FourthBatchFlowerChecks() {}

    private static void check(boolean ok, String detail) {
        if (!ok) throw new IllegalStateException("产魔花验收失败：" + detail);
    }

    static void run(World world) throws Exception {
        int y = world.getMaxHeight() - 44;
        rosa(world.getBlockAt(1944, y, 1608));
        rafflowsia(world.getBlockAt(1944, y, 1656));
        org.bukkit.Bukkit.getLogger().info("CE_ACCEPT FOURTH_BATCH 阿卡纳蔷薇祛魔、诅咒保留、附魔书、经验球优先，噬草花最近目标与拆放保留通过");
    }

    private static Item drop(World world, Location center, ItemStack stack) {
        var item = world.dropItem(center, stack);
        item.setVelocity(new org.bukkit.util.Vector());
        item.setGravity(false);
        item.setTicksLived(20);
        return item;
    }

    private static void rosa(Block site) throws Exception {
        World world = site.getWorld();
        var center = site.getLocation().toCenterLocation();
        site.getRelative(0, -1, 0).setType(Material.DIRT, false);
        try {
            var flower = DeviceChecks.place(site.getLocation(), "rosa_arcana", FlowerController.class);
            check(flower.capacity() == 6000, "蔷薇容量");
            // 附魔剑：非诅咒转经验，诅咒保留，维修惩罚按剩余诅咒数计算
            var sword = new ItemStack(Material.DIAMOND_SWORD);
            sword.addUnsafeEnchantment(Enchantment.SHARPNESS, 2);
            sword.addUnsafeEnchantment(Enchantment.VANISHING_CURSE, 1);
            sword.addUnsafeEnchantment(Enchantment.BINDING_CURSE, 1);
            int swordXp = Enchantment.SHARPNESS.getMinModifiedCost(2);
            var swordItem = drop(world, center, sword);
            flower.serverTick();
            check(!swordItem.isValid() && flower.mana() == 0, "附魔剑未被祛魔或当刻直接加魔");
            Item replacement = null;
            for (Item i : world.getNearbyEntitiesByType(Item.class, center, 1.5)) {
                if (i.getItemStack().getType() == Material.DIAMOND_SWORD) replacement = i;
            }
            check(replacement != null, "未生成祛魔后的剑");
            var rs = replacement.getItemStack();
            var rsEnchants = rs.getEnchantments();
            check(!rsEnchants.containsKey(Enchantment.SHARPNESS)
                    && rsEnchants.containsKey(Enchantment.VANISHING_CURSE)
                    && rsEnchants.containsKey(Enchantment.BINDING_CURSE), "附魔保留错误 " + rsEnchants);
            check(Integer.valueOf(3).equals(rs.getData(DataComponentTypes.REPAIR_COST)),
                    "维修惩罚应为 3，实际 " + rs.getData(DataComponentTypes.REPAIR_COST));
            var orbs = world.getNearbyEntitiesByType(ExperienceOrb.class, center, 1.5);
            check(orbs.size() == 1 && orbs.iterator().next().getExperience() == swordXp,
                    "祛魔经验球错误 " + orbs.size() + " 期望 " + swordXp);
            replacement.remove();
            flower.serverTick();
            check(flower.mana() == Math.min(6000L, swordXp * 50L) && world.getNearbyEntitiesByType(
                    ExperienceOrb.class, center, 1.5).isEmpty(), "经验球未被法师吸收 " + flower.mana());
            flower.drain(flower.mana());
            // 只有诅咒的附魔书不应被处理
            var cursedBook = new ItemStack(Material.ENCHANTED_BOOK);
            cursedBook.addUnsafeEnchantment(Enchantment.BINDING_CURSE, 1);
            var cursedBookItem = drop(world, center, cursedBook);
            flower.serverTick();
            check(cursedBookItem.isValid() && flower.mana() == 0, "仅诅咒附魔书被消耗或加魔");
            cursedBookItem.remove();
            // 附魔书祛魔后变普通书
            var book = new ItemStack(Material.ENCHANTED_BOOK);
            book.addUnsafeEnchantment(Enchantment.SHARPNESS, 1);
            int bookXp = Enchantment.SHARPNESS.getMinModifiedCost(1);
            var bookItem = drop(world, center, book);
            flower.serverTick();
            check(!bookItem.isValid(), "附魔书未被祛魔");
            Item plainBook = null;
            for (Item i : world.getNearbyEntitiesByType(Item.class, center, 1.5)) {
                if (i.getItemStack().getType() == Material.BOOK) plainBook = i;
            }
            check(plainBook != null && plainBook.getItemStack().getEnchantments().isEmpty()
                    && Integer.valueOf(0).equals(plainBook.getItemStack().getData(DataComponentTypes.REPAIR_COST)),
                    "空附魔书未转为普通书");
            var bookOrbs = world.getNearbyEntitiesByType(ExperienceOrb.class, center, 1.5);
            check(bookOrbs.size() == 1 && bookOrbs.iterator().next().getExperience() == bookXp, "附魔书经验球错误");
            plainBook.remove();
            flower.serverTick();
            check(flower.mana() == Math.min(6000L, bookXp * 50L), "附魔书经验未入魔");
            flower.drain(flower.mana());
            world.getNearbyEntitiesByType(Item.class, center, 2).forEach(Item::remove);
            world.getNearbyEntitiesByType(ExperienceOrb.class, center, 2).forEach(Entity::remove);
            // 经验球优先于祛魔；下一 tick 才处理附魔剑
            world.spawn(center, ExperienceOrb.class, orb -> orb.setExperience(1));
            var prioritySword = new ItemStack(Material.DIAMOND_SWORD);
            prioritySword.addUnsafeEnchantment(Enchantment.SHARPNESS, 1);
            var priorityItem = drop(world, center, prioritySword);
            flower.serverTick();
            check(flower.mana() == 50 && priorityItem.isValid(), "经验球未优先于祛魔");
            flower.serverTick();
            check(flower.mana() == 50 && !priorityItem.isValid(), "第二 tick 未祛魔");
            world.getNearbyEntitiesByType(Item.class, center, 2).forEach(Item::remove);
            world.getNearbyEntitiesByType(ExperienceOrb.class, center, 2).forEach(Entity::remove);
        } finally {
            world.getNearbyEntitiesByType(Item.class, center, 2).forEach(Entity::remove);
            world.getNearbyEntitiesByType(ExperienceOrb.class, center, 2).forEach(Entity::remove);
            CraftEngineBlocks.remove(site, false);
            site.getRelative(0, -1, 0).setType(Material.AIR, false);
        }
    }

    private static void rafflowsia(Block site) throws Exception {
        World world = site.getWorld();
        site.getRelative(0, -1, 0).setType(Material.DIRT, false);
        var a = site.getRelative(2, 0, 0);
        var b = site.getRelative(0, 0, 3);
        var c = site.getRelative(-2, 0, 0);
        List<Block> all = List.of(site, a, b, c);
        for (Block block : List.of(a, b, c)) block.getRelative(0, -1, 0).setType(Material.DIRT, false);
        try {
            var raff = DeviceChecks.place(site.getLocation(), "rafflowsia", FlowerController.class);
            check(raff.capacity() == 638554, "噬草花容量");
            DeviceChecks.place(a.getLocation(), "endoflame", FlowerController.class);
            DeviceChecks.place(b.getLocation(), "thermalily", FlowerController.class);
            // 40 刻一次；先吃最近的东侧火红莲（距离 2），再吃北侧炽玫瑰（距离 3）
            for (int i = 0; i < 39; i++) raff.serverTick();
            check(raff.mana() == 0 && CraftEngineBlocks.isCustomBlock(a), "40 刻前提前进食");
            raff.serverTick();
            check(raff.mana() == 2000 && a.isEmpty() && CraftEngineBlocks.isCustomBlock(b),
                    "未优先吃最近的花 mana=" + raff.mana() + " a=" + a.getType() + " b=" + b.getType());
            for (int i = 0; i < 40; i++) raff.serverTick();
            check(raff.mana() == 4100 && b.isEmpty(), "第二朵花品种收益错误 mana=" + raff.mana());
            DeviceChecks.place(c.getLocation(), "endoflame", FlowerController.class);
            for (int i = 0; i < 40; i++) raff.serverTick();
            check(raff.mana() == 6200 && c.isEmpty(), "第三次连击收益错误 mana=" + raff.mana());
            var before = raff.rafflowsiaHistory();
            String recent = before.recentCsv();
            int streak = before.streakLength(), repeats = before.repeats();
            // 拆下噬草花，检查掉落物携带进度
            var ce = BreweryChecks.createPlayer(world);
            var player = ce.platformPlayer();
            check(player.breakBlock(site), "噬草花拆除失败");
            Item dropped = null;
            for (Item item : world.getNearbyEntitiesByType(Item.class, site.getLocation().toCenterLocation(), 2)) {
                if (BotaniaItems.isAny(item.getItemStack(), "botania:rafflowsia")) dropped = item;
            }
            check(dropped != null, "噬草花未掉落");
            var stack = dropped.getItemStack();
            var pdc = stack.getPersistentDataContainer();
            check(pdc.has(new org.bukkit.NamespacedKey("cebotania", "rafflowsia_streak")),
                    "掉落物缺少连击数据");
            dropped.remove();
            player.getInventory().setItemInMainHand(stack);
            var hit = new BlockHitResult(new Vec3d(site.getX() + .5, site.getY(), site.getZ() + .5), Direction.UP,
                    new BlockPos(site.getX(), site.getY() - 1, site.getZ()), false);
            var ctx = new UseOnContext(BukkitAdaptor.adapt(world), ce, InteractionHand.MAIN_HAND,
                    BukkitAdaptor.adapt(player.getInventory().getItemInMainHand()), hit);
            check(CraftEngineItems.byId("botania:rafflowsia").behavior().useOnBlock(ctx).success(), "噬草花重新放置失败");
            var pos = new BlockPos(site.getX(), site.getY(), site.getZ());
            var restored = BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(pos)
                    .controller.get(FlowerController.class, 0);
            var after = restored.rafflowsiaHistory();
            check(after != null && recent.equals(after.recentCsv()) && streak == after.streakLength()
                    && repeats == after.repeats(), "拆放后连击历史丢失 " + after.recentCsv() + "/" + after.streakLength());
            // 魔力不随拆放保留；再吃一颗同种火红莲，若历史保留则重复次数递增产出 1000 而非 2000
            DeviceChecks.place(c.getLocation(), "endoflame", FlowerController.class);
            for (int i = 0; i < 40; i++) restored.serverTick();
            check(restored.mana() == 1000 && c.isEmpty(), "拆放后连击衰减错误 mana=" + restored.mana());
        } finally {
            world.getNearbyEntitiesByType(Item.class, site.getLocation().toCenterLocation(), 12).forEach(Entity::remove);
            for (Block block : all) {
                CraftEngineBlocks.remove(block, false);
                block.getRelative(0, -1, 0).setType(Material.AIR, false);
            }
        }
    }
}
