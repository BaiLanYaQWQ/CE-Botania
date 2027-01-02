package acceptance;

import com.destroystokyo.paper.event.block.BlockDestroyEvent;
import net.bailanya.cebotania.block.ManaBursts;
import net.bailanya.cebotania.block.ManaFlameController;
import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.block.ManaPrismController;
import net.bailanya.cebotania.block.SpreaderController;
import net.bailanya.cebotania.block.lens.Lens;
import net.bailanya.cebotania.block.lens.LensStack;
import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import static acceptance.BreweryChecks.click;
import static acceptance.DeviceChecks.place;

/** 隔离世界内沿北向打一条直线，手动推进实束；不依赖调度器先后顺序。 */
final class PrismFlameChecks {
    private final World world;
    private final BukkitServerPlayer player;
    private final ManaBursts bursts = new ManaBursts();
    private final Location origin;
    private ManaPrismController prism;

    private PrismFlameChecks(World world) throws Exception {
        this.world = world;
        player = BreweryChecks.createPlayer(world);
        origin = new Location(world, 1208, world.getMaxHeight() - 28, 1215);
    }

    static void run(JavaPlugin plugin, World world, Runnable next, Consumer<String> failure) {
        check("acceptance".equals(world.getName()), "只能在隔离验收世界运行");
        world.addPluginChunkTicket(75, 75, plugin);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                var test = new PrismFlameChecks(world);
                try {
                    test.inventory();
                    test.flash();
                    test.mining(plugin);
                    test.reflectAndPass();
                    test.transfer();
                } finally {
                    test.bursts.clear();
                }
                plugin.getLogger().info("CE_ACCEPT PRISM_FLAME 槽位、拆除、红石、复合、浸水、挖掘、衰减、探测通过");
                next.run();
            } catch (Throwable error) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "棱镜和闪光验收失败", error);
                failure.accept(error.toString());
            } finally {
                world.removePluginChunkTicket(75, 75, plugin);
            }
        }, 5L);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("魔力棱镜：" + message);
    }

    private Location at(int distance) { return origin.clone().subtract(0, 0, distance); }
    private Block block(int distance) { return at(distance).getBlock(); }
    private BlockPos pos(int distance) {
        var at = at(distance);
        return new BlockPos(at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }
    private boolean flag(int distance, String name) {
        var state = CraftEngineBlocks.getCustomBlockState(block(distance));
        return state.get(state.<Boolean>getProperty(name));
    }
    private static ItemStack lens(String name) { return BotaniaItems.create("botania:lens_" + name); }
    private void install(ItemStack stack) {
        check(click(player, at(2), stack) && prism.lens().isSimilar(stack) && prism.lens().getAmount() == 1
                && flag(2, "has_lens"), "安装或换装失败：" + BotaniaItems.idOf(stack));
    }
    private void shoot(long mana, int ticks) {
        check(bursts.launch(at(0).toCenterLocation(), pos(0), new Vector(0, 0, -1), SpreaderController.Variant.MANA, mana),
                "上一束没有结束");
        for (int i = 0; i < ticks; i++) bursts.tick(List.of());
    }
    private int count(ItemStack stack) {
        return Arrays.stream(player.platformPlayer().getInventory().getStorageContents())
                .filter(item -> item != null && item.isSimilar(stack)).mapToInt(ItemStack::getAmount).sum();
    }
    private void inventory() {
        for (var kind : Lens.values()) check(Lens.of(lens(kind.name().toLowerCase(java.util.Locale.ROOT))) == kind,
                "物品映射错误：" + kind);
        prism = place(at(2), "prism", ManaPrismController.class);
        var inventory = player.platformPlayer().getInventory();
        inventory.clear();
        var speed = lens("speed");
        install(speed.asQuantity(3));
        check(count(speed) == 2, "整叠被装入");
        check(click(player, at(2), speed.asQuantity(2)) && count(speed) == 3 && !flag(2, "has_lens"), "同物品没有取回");
        inventory.clear();
        install(speed);
        var pair = LensStack.attach(speed, LensStack.tint(lens("light"), DyeColor.BLUE));
        install(pair);
        check(count(speed) == 1 && !click(player, at(2), new ItemStack(Material.STONE)), "换装没有返还或错误接收石头");
        var data = new CompoundTag();
        prism.saveCustomData(data);
        check(click(player, at(2), ItemStack.empty()) && prism.lens().isEmpty(), "读档前清槽失败");
        prism.loadCustomData(data);
        prism.serverTick();
        check(prism.lens().equals(pair), "复合透镜存档丢组件");
        inventory.clear();
        check(click(player, at(2), ItemStack.empty()) && count(pair) == 1 && prism.lens().isEmpty(), "空主手没有取回");
        install(pair);
        check(player.platformPlayer().breakBlock(block(2)), "拆除失败");
        var drops = world.getNearbyEntitiesByType(Item.class, at(2).toCenterLocation(), 1.2);
        var lenses = drops.stream().map(Item::getItemStack).filter(stack -> Lens.of(stack) != null).toList();
        check(lenses.equals(List.of(pair)), "拆除未精确掉落一枚复合镜");
        drops.forEach(Item::remove);
        prism = place(at(2), "prism", ManaPrismController.class);
    }

    private ManaFlameController flame() {
        var entity = BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(pos(5));
        return entity == null ? null : entity.controller.get(ManaFlameController.class, 0);
    }

    private void flash() {
        var fresh = place(at(5), "mana_flame", ManaFlameController.class);
        check(fresh.color() == 0x20ff20 && !flag(5, "waterlogged"), "手动放置的闪光初始状态错误");
        fresh.serverTick();
        CraftEngineBlocks.remove(block(5), false);
        var pair = LensStack.attach(lens("speed"), LensStack.tint(lens("light"), DyeColor.BLUE));
        install(pair);
        var wire = block(2).getRelative(0, 1, 0);
        block(6).setType(Material.STONE);
        block(5).setType(Material.WATER, false);
        wire.setType(Material.REDSTONE_BLOCK);
        prism.serverTick();
        check(flag(2, "powered"), "未读取相邻红石");
        shoot(160, 32);
        check(flame() == null && block(5).getType() == Material.WATER, "供电仍施加闪光");
        wire.setType(Material.AIR);
        prism.serverTick();
        check(!flag(2, "powered"), "断电未恢复");
        shoot(160, 12);
        check(click(player, at(2), ItemStack.empty()), "飞行中取出失败");
        for (int i = 0; i < 8; i++) bursts.tick(List.of());
        var flame = flame();
        check(flame != null && flag(5, "waterlogged") && flame.color() == DyeColor.BLUE.getColor().asRGB(),
                "速度或附镜没有作用，或取镜改变了飞行快照");
        var tag = new CompoundTag();
        flame.saveCustomData(tag);
        flame.setColor(0);
        flame.loadCustomData(tag);
        check(flame.color() == DyeColor.BLUE.getColor().asRGB(), "闪光颜色未持久化");
        install(lens("light"));
        shoot(160, 32);
        check(flame() == null && block(5).getType() == Material.WATER, "移除闪光后未还原水源");
        block(5).setType(Material.AIR, false);
        var second = place(at(4), "prism", ManaPrismController.class);
        shoot(160, 32);
        check(flame() == null, "未供电空槽未清除来源镜");
        var power = block(4).getRelative(0, 1, 0);
        power.setType(Material.REDSTONE_BLOCK);
        second.serverTick();
        shoot(160, 32);
        check(flame() != null && !flag(5, "waterlogged") && flame().color() == 0xffffff, "供电棱镜应保留前一镜");
        power.setType(Material.AIR);
        CraftEngineBlocks.remove(block(4), false);
        shoot(160, 32);
        check(flame() == null && block(5).isEmpty(), "干燥闪光未移除");
    }

    private void mining(JavaPlugin plugin) {
        install(lens("mine"));
        shoot(23, 35);
        check(block(6).getType() == Material.STONE, "不足 24 仍然挖掘");
        var cancel = new Listener() {
            @EventHandler public void veto(BlockDestroyEvent event) {
                if (event.getBlock().equals(block(6))) event.setCancelled(true);
            }
        };
        Bukkit.getPluginManager().registerEvents(cancel, plugin);
        try { shoot(24, 35); } finally { HandlerList.unregisterAll(cancel); }
        check(block(6).getType() == Material.STONE, "忽略挖掘保护");
        shoot(24, 35);
        var items = world.getNearbyEntitiesByType(Item.class, at(6).toCenterLocation(), 1);
        check(block(6).isEmpty() && items.size() == 1 && items.iterator().next().getItemStack().equals(new ItemStack(Material.COBBLESTONE)),
                "挖掘没有精确掉落一块圆石");
        items.forEach(Item::remove);
        block(6).setType(Material.BEDROCK);
        shoot(160, 35);
        check(block(6).getType() == Material.BEDROCK, "破坏不可采方块");
        block(6).setType(Material.AIR);
    }

    private void reflectAndPass() {
        block(6).setType(Material.STONE);
        install(lens("bounce"));
        var back = place(at(0), "mana_pool", ManaPoolController.class);
        shoot(160, 59);
        check(back.mana() == 160, "反射没有回到已离开的源格");
        CraftEngineBlocks.remove(block(0), false);
        install(lens("phantom"));
        var beyond = place(at(8), "mana_pool", ManaPoolController.class);
        shoot(160, 45);
        check(beyond.mana() == 160 && block(6).getType() == Material.STONE, "虚化没有穿过完整方块");
        CraftEngineBlocks.remove(block(8), false);
        block(6).setType(Material.AIR);
    }

    private void transfer() {
        var pool = place(at(15), "mana_pool", ManaPoolController.class);
        check(click(player, at(2), ItemStack.empty()), "清空棱镜失败");
        shoot(160, 80);
        long plain = pool.extract(160);
        check(plain == 104, "空镜阻断或改变了无镜衰减：" + plain);
        install(lens("efficiency"));
        shoot(160, 80);
        long efficient = pool.extract(160);
        check(efficient == 155, "效率镜未按小数衰减：" + efficient);
        install(LensStack.attach(lens("speed"), lens("efficiency")));
        shoot(160, 42);
        long combined = pool.extract(160);
        check(combined == 130, "主附镜未按顺序且仅施加一次：" + combined);
        install(LensStack.attach(lens("mine"), lens("warp")));
        block(6).setType(Material.STONE);
        world.getChunkAt(at(-1));
        var source = DeviceChecks.spreader(at(0), "mana_spreader");
        source.insert(160);
        source.serverTick();
        check(source.mana() == 0 && block(6).getType() == Material.STONE && pool.mana() == 0, "探测阻断发射或提前修改世界");
        for (int i = 0; i < 80; i++) BotaniaRuntime.tickBus().bursts().tick(List.of());
        check(block(6).isEmpty() && pool.mana() == 84, "挖掘实束未扣除 24 后交付");
        var drops = world.getNearbyEntitiesByType(Item.class, at(-1).toCenterLocation(), .75);
        check(drops.size() == 1 && drops.iterator().next().getItemStack().getType() == Material.COBBLESTONE
                && world.getNearbyEntitiesByType(Item.class, at(6).toCenterLocation(), 1).isEmpty(), "附加传送镜没有把掉落物送回源后方");
        drops.forEach(Item::remove);
        DeviceChecks.removeSpreader(at(0));
        click(player, at(2), ItemStack.empty());
        CraftEngineBlocks.remove(block(2), false);
        CraftEngineBlocks.remove(block(15), false);
    }
}
