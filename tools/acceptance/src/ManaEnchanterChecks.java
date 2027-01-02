package acceptance;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemEnchantments;
import net.bailanya.cebotania.block.ManaEnchanterController;
import net.bailanya.cebotania.block.ManaEnchanterController.Stage;
import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.block.SparkNetwork;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Map;

import static acceptance.BreweryChecks.click;

/** 仅供隔离验收服调用。两个朝向共用一处独立的高空场地。 */
final class ManaEnchanterChecks {
    private static final int[][] PYLONS = {{-5, 0}, {5, 0}, {-4, -3}, {-4, 3}, {4, -3}, {4, 3}};

    static void run(World world) throws Exception {
        var at = new Location(world, 1000, world.getMaxHeight() - 20, 1000);
        world.getChunkAt(at);
        var ce = BreweryChecks.createPlayer(world);
        for (var axis : new Direction.Axis[]{Direction.Axis.X, Direction.Axis.Z}) {
            try {
                ce.platformPlayer().getInventory().clear();
                var table = form(at, ce, axis);
                if (axis == Direction.Axis.X) complete(at, ce, table);
                else interrupt(at, ce, table);
            } finally {
                for (int y = 1; y >= -1; y--) for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
                    var block = at.getBlock().getRelative(x, y, z);
                    if (CraftEngineBlocks.isCustomBlock(block)) CraftEngineBlocks.remove(block, false);
                    if (!block.isEmpty()) block.setType(Material.AIR, false);
                }
                world.getNearbyEntitiesByType(Item.class, at, 7).forEach(Item::remove);
            }
        }
        Bukkit.getLogger().info("CE_ACCEPT MANA_ENCHANTER axes=x,z structure=obsidian,flowers,pylons"
                + " mana=beam,spark refund=interrupt,break reload=true");
    }

    private static ManaEnchanterController form(Location at, BukkitServerPlayer ce, Direction.Axis axis) {
        var center = at.getBlock();
        center.setType(Material.LAPIS_BLOCK, false);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            int distance = Math.abs(x) + Math.abs(z);
            if (Math.abs(x) == 1 && Math.abs(z) == 1) {
                flower(center.getRelative(x, 0, z), "white_mystical_flower");
            } else if (distance < 4) {
                center.getRelative(x, -1, z).setType(x == 0 ? Material.CRYING_OBSIDIAN : Material.OBSIDIAN, false);
            }
        }
        for (var offset : PYLONS) {
            var base = center.getRelative(offset[axis == Direction.Axis.X ? 0 : 1], 0, offset[axis == Direction.Axis.X ? 1 : 0]);
            flower(base, offset[0] < 0 ? "blue_shiny_flower" : "potted_red_mystical_flower");
            place(base.getRelative(BlockFace.UP), "mana_pylon");
        }
        var pillar = center.getRelative(axis == Direction.Axis.X ? 5 : 0, 1, axis == Direction.Axis.Z ? 5 : 0);
        CraftEngineBlocks.remove(pillar, false);
        wand(ce, center);
        check(center.getType() == Material.LAPIS_BLOCK, "少一座水晶仍能成型");
        place(pillar, "mana_pylon");
        wand(ce, center);
        return controller(at, axis);
    }

    private static ManaEnchanterController controller(Location at, Direction.Axis axis) {
        var center = at.getBlock();
        var state = CraftEngineBlocks.getCustomBlockState(center);
        check(state != null && !state.isEmpty() && state.owner().value().id().equals(Key.of("botania:enchanter"))
                && state.get(state.<Direction.Axis>getProperty("facing")) == axis, "成型或长轴错误：" + axis);
        var storage = BukkitAdaptor.adapt(at.getWorld()).storageWorld();
        var entity = storage.getBlockEntityAtIfLoaded(new BlockPos(center.getX(), center.getY(), center.getZ()));
        var table = entity == null ? null : entity.controller.get(ManaEnchanterController.class, 0);
        check(table != null && table.insert(1) == 0, "缺少方块实体或空闲时收魔");
        return table;
    }

    private static void flower(Block block, String id) {
        block.getRelative(BlockFace.DOWN).setType(Material.DIRT, false);
        place(block, id);
    }

    private static void place(Block block, String name) {
        check(CraftEngineBlocks.place(block.getLocation(), Key.of("botania", name), false), "无法放置" + name);
    }

    private static void wand(BukkitServerPlayer ce, Block center) {
        var player = ce.platformPlayer();
        player.getInventory().setItemInMainHand(BotaniaItems.create(BotaniaItems.WAND));
        new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, player.getInventory().getItemInMainHand(),
                center, BlockFace.UP, EquipmentSlot.HAND).callEvent();
    }

    private static Item book(Location at, Map<Enchantment, Integer> entries) {
        var stack = ItemStack.of(Material.ENCHANTED_BOOK);
        stack.setData(DataComponentTypes.STORED_ENCHANTMENTS, ItemEnchantments.itemEnchantments(entries));
        return at.getWorld().dropItem(at.clone().add(1.5, .25, .5), stack);
    }

    private static void ticks(ManaEnchanterController table, int count) {
        for (int i = 0; i < count; i++) table.serverTick();
    }

    private static void reload(ManaEnchanterController table) {
        var saved = new CompoundTag();
        table.saveCustomData(saved);
        var stage = table.stage();
        int elapsed = table.stageTicks();
        long mana = table.mana(), cost = table.capacity();
        table.onUnload();
        table.loadCustomData(saved);
        table.onLoad();
        check(stage == table.stage() && elapsed == table.stageTicks() && mana == table.mana() && cost == table.capacity(),
                "存档往返改变了阶段、进度或魔力：" + stage);
    }

    private static void complete(Location at, BukkitServerPlayer ce, ManaEnchanterController table) {
        var inventory = ce.platformPlayer().getInventory();
        var sword = ItemStack.of(Material.DIAMOND_SWORD);
        sword.editMeta(meta -> meta.customName(Component.text("附魔台验收剑")));
        var enchanted = sword.clone();
        enchanted.addEnchantment(Enchantment.SHARPNESS, 1);
        check(!click(ce, at, ItemStack.of(Material.BOOK)) && !click(ce, at, sword.asQuantity(2))
                && !click(ce, at, enchanted), "接收了普通书、堆叠物或已附魔物");
        check(click(ce, at, sword) && inventory.getItemInMainHand().isEmpty(), "未移交输入");
        check(click(ce, at, ItemStack.empty()) && inventory.containsAtLeast(sword, 1), "取回时丢失组件");
        inventory.clear();
        check(click(ce, at, sword), "无法再次放入物品");
        var wand = BotaniaItems.create(BotaniaItems.WAND);
        var outside = book(at.clone().add(0, 1, 0), Map.of(Enchantment.SHARPNESS, 1));
        book(at, Map.of(Enchantment.PROTECTION, 3));
        click(ce, at, wand);
        check(table.stage() == Stage.IDLE, "越界书或不适用的附魔触发了仪式");
        outside.remove();
        var first = book(at, Map.of(Enchantment.SHARPNESS, 5, Enchantment.UNBREAKING, 3));
        var second = book(at, Map.of(Enchantment.MENDING, 1));
        click(ce, at, wand);
        ticks(table, 39);
        reload(table);
        table.serverTick();
        check(table.stage() == Stage.GATHER_ENCHANTS && table.stageTicks() == 40, "同一本书每轮应只读取一项");
        book(at, Map.of(Enchantment.SMITE, 4, Enchantment.SHARPNESS, 2));
        ticks(table, 20);
        check(table.stage() == Stage.GATHER_MANA && table.room() == 0, "冲突、重复附魔或计费时机错误");
        table.serverTick();
        check(table.room() == 447_890, "锋利五、耐久三、经验修补一总魔耗错误：" + table.capacity());
        DeviceChecks.burst(at);
        check(table.mana() == 160, "魔力束未接入附魔台");
        var poolAt = at.clone().add(3, 0, 3);
        var pool = DeviceChecks.place(poolAt, "mana_pool", ManaPoolController.class);
        pool.insert(1000);
        var source = SparkNetwork.spawn(at.getWorld(), poolAt.getBlockX(), poolAt.getBlockY(), poolAt.getBlockZ(), "botania:mana_pool");
        check(source != null && click(ce, at, BotaniaItems.create("botania:spark", 2))
                && inventory.getItemInMainHand().getAmount() == 1, "火花安装或扣除错误");
        SparkNetwork.tick(at.getWorld());
        check(pool.mana() == 0 && table.mana() == 1160, "火花供魔不守恒");
        source.remove();
        ticks(table, 37);
        reload(table);
        check(table.mana() == 1160 && table.insert(Long.MAX_VALUE) == 447_890 - 1160, "断供或补满后魔力错误");
        ticks(table, 100);
        check(table.stage() == Stage.DO_ENCHANT && table.stageTicks() == 99 && table.room() == 0, "过早写入附魔");
        reload(table);
        ticks(table, 20);
        check(table.stage() == Stage.RESET && table.stageTicks() == 19 && table.mana() == 0, "复位计时错误");
        reload(table);
        click(ce, at, ItemStack.empty());
        check(!inventory.contains(Material.DIAMOND_SWORD), "复位前取出了成品");
        table.serverTick();
        click(ce, at, ItemStack.empty());
        sword.addEnchantment(Enchantment.SHARPNESS, 5);
        sword.addEnchantment(Enchantment.UNBREAKING, 3);
        sword.addEnchantment(Enchantment.MENDING, 1);
        check(inventory.containsAtLeast(sword, 1) && inventory.all(Material.DIAMOND_SWORD).size() == 1,
                "成品、附魔等级、原有组件或数量错误");
        check(first.isValid() && second.isValid(), "外部附魔书被消耗");
        // 再开一次仪式，直接挖掉中心，验证火花与物品的唯一返还路径。
        var spare = ItemStack.of(Material.GOLDEN_SWORD);
        check(click(ce, at, spare) && click(ce, at, wand), "第二次放入或启动失败");
        ticks(table, 21);
        check(table.stage() == Stage.GATHER_ENCHANTS && CraftEngineBlocks.remove(at.getBlock(), false), "无法拆除工作中的中心");
        var drops = at.getWorld().getNearbyEntitiesByType(Item.class, at, 2);
        check(drops.stream().filter(e -> spare.equals(e.getItemStack())).count() == 1
                && drops.stream().filter(e -> BotaniaItems.isAny(e.getItemStack(), "botania:spark")).count() == 1,
                "拆除中心时没有分别返还一件输入和一个火花");
    }

    private static void interrupt(Location at, BukkitServerPlayer ce, ManaEnchanterController table) {
        var input = ItemStack.of(Material.IRON_SWORD);
        var wand = BotaniaItems.create(BotaniaItems.WAND);
        click(ce, at, input);
        var original = book(at, Map.of(Enchantment.SHARPNESS, 1));
        click(ce, at, wand);
        original.remove();
        ticks(table, 20);
        check(table.stage() == Stage.IDLE, "首轮前移走全部书未取消");
        var source = book(at, Map.of(Enchantment.SHARPNESS, 1));
        click(ce, at, wand);
        ticks(table, 20);
        source.remove();
        ticks(table, 21);
        check(table.capacity() == 24_937 && table.insert(13) == 13, "已读附魔随书消失或单项费用错误");
        reload(table);
        CraftEngineBlocks.remove(at.getBlock().getRelative(0, 1, 5), false);
        table.serverTick();
        check(at.getBlock().getType() == Material.LAPIS_BLOCK && table.room() == 0, "结构被拆后未退化");
        var drops = at.getWorld().getNearbyEntitiesByType(Item.class, at, 2);
        check(drops.size() == 1 && drops.iterator().next().getItemStack().equals(input), "中断未原样返还唯一输入");
        place(at.getBlock().getRelative(0, 1, 5), "mana_pylon");
        wand(ce, at.getBlock());
        var idle = controller(at, Direction.Axis.Z);
        at.getBlock().getRelative(BlockFace.DOWN).setType(Material.AIR, false);
        ticks(idle, 9);
        check(CraftEngineBlocks.isCustomBlock(at.getBlock()), "空闲不足十刻就退化");
        idle.serverTick();
        check(at.getBlock().getType() == Material.LAPIS_BLOCK, "底座中心缺失十刻后未退化");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("魔力附魔台：" + message);
    }
}
