package acceptance;

import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.block.ManaPumpController;
import net.bailanya.cebotania.entity.ManaPoolMinecart;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Comparator;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.RideableMinecart;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.vehicle.VehicleUpdateEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.UUID;
import java.util.function.Consumer;

/** 仅供一次性隔离世界使用。逐刻检查与真实行驶、区块卸载分开，避免依赖调度任务的先后顺序。 */
final class ManaPumpChecks {
    private static final int X = 1192, Z = 1192;
    private final JavaPlugin plugin;
    private final World world;
    private final Runnable next;
    private final Consumer<String> failure;
    private final Block rail, pump, pool, power, comparator, wire;
    private final Player player;
    private UUID cartId;

    static void run(JavaPlugin plugin, World world, Runnable next, Consumer<String> failure) {
        try {
            check("acceptance".equals(world.getName()), "仅允许在隔离世界执行");
            var test = new ManaPumpChecks(plugin, world, next, failure);
            world.addPluginChunkTicket(X >> 4, Z >> 4, plugin);
            test.later(5, test::start);
        } catch (Exception error) {
            failure.accept("魔力泵验收初始化失败：" + error);
        }
    }

    private ManaPumpChecks(JavaPlugin plugin, World world, Runnable next, Consumer<String> failure) throws Exception {
        this.plugin = plugin;
        this.world = world;
        this.next = next;
        this.failure = failure;
        rail = world.getBlockAt(X, world.getMaxHeight() - 24, Z);
        pump = rail.getRelative(BlockFace.EAST);
        pool = pump.getRelative(BlockFace.EAST);
        power = pump.getRelative(BlockFace.UP);
        comparator = pump.getRelative(BlockFace.SOUTH);
        wire = comparator.getRelative(BlockFace.SOUTH);
        player = TabletChecks.createPlayer(world);
        player.setGameMode(GameMode.SURVIVAL);
        var handle = player.getClass().getMethod("getHandle").invoke(player);
        handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(handle, X - .5, (double) rail.getY(), Z + .5);
    }

    private void start() {
        for (int z = -4; z <= 4; z++) {
            rail.getRelative(0, -1, z).setType(Material.STONE);
            rail.getRelative(0, 0, z).setType(Material.RAIL);
        }
        comparator.getRelative(BlockFace.DOWN).setType(Material.STONE);
        wire.getRelative(BlockFace.DOWN).setType(Material.STONE);
        var data = (Comparator) Material.COMPARATOR.createBlockData();
        data.setFacing(BlockFace.NORTH);
        comparator.setBlockData(data);
        wire.setType(Material.REDSTONE_WIRE);
        var source = DeviceChecks.place(pool.getLocation(), "mana_pool", ManaPoolController.class);
        source.setMana(100_000);
        var device = face(Direction.EAST);
        var stack = BotaniaItems.create(ManaPoolMinecart.ITEM);
        check(stack != null, "缺少魔力池矿车物品");
        checkProtection(stack);
        var cart = place(EquipmentSlot.HAND, stack);
        var stand = world.spawn(rail.getLocation(), ArmorStand.class);
        try {
            check(!cart.addPassenger(stand) && cart.isEmpty(), "允许实体乘坐");
        } finally { stand.remove(); }
        pulse(cart, device);
        check(source.mana() == 90_000 && ManaPoolMinecart.mana(cart) == 10_000, "池向车单刻速率错误");
        check(state("active") && device.innerRingPos() > 0 && device.comparatorSignal() == 0, "启动、泵头或低储量读数错误");
        later(16, this::pause);
    }

    private void pause() {
        var source = controller(pool, ManaPoolController.class);
        var cart = cart();
        check(ManaPoolMinecart.mana(cart) == 100_000 && source.mana() == 0, "静止矿车未逐刻输送");
        check(!state("active") && DeviceChecks.power(wire) == 1, "空池停机或比较器实际输出错误");
        power.setType(Material.REDSTONE_BLOCK);
        source.setMana(40_000);
        later(4, () -> {
            var device = controller(pump, ManaPumpController.class);
            check(state("powered") && !state("active") && device.comparatorSignal() == 1
                    && source.mana() == 40_000 && ManaPoolMinecart.mana(cart) == 100_000, "红石停机或保留读数失败");
            power.setType(Material.AIR);
            pulse(cart, device);
            check(!state("powered") && state("active") && source.mana() == 30_000, "断电后未恢复");
            var sideways = face(Direction.NORTH);
            pulse(cart, sideways);
            check(!state("active") && sideways.comparatorSignal() == 0 && source.mana() == 30_000, "侧向泵参与输送");
            var reverse = face(Direction.WEST);
            pulse(cart, reverse);
            check(source.mana() == 40_000 && ManaPoolMinecart.mana(cart) == 100_000 && state("active"), "车向池单刻速率错误");
            source.setMana(999_999);
            pulse(cart, reverse);
            pulse(cart, reverse);
            check(source.mana() == 1_000_000 && ManaPoolMinecart.mana(cart) == 90_000 && !state("active"), "满池截顶或停机错误");
            CraftEngineBlocks.remove(pool, false);
            pulse(cart, reverse);
            check(reverse.comparatorSignal() == 0 && !state("active"), "无池时未清空读数");
            cart.setVelocity(new Vector(0, 0, .28));
            later(6, this::unload);
        });
    }

    private void unload() {
        var cart = cart();
        check(cart.getLocation().getBlockZ() > Z && cart.getLocation().getBlockX() == X, "矿车没有沿轨道移动");
        cart.setVelocity(new Vector());
        check(cart.teleport(rail.getLocation().add(.5, .0625, .5)), "无法复位矿车");
        world.removePluginChunkTicket(X >> 4, Z >> 4, plugin);
        check(world.unloadChunkRequest(X >> 4, Z >> 4), "无法请求卸载区块");
        later(5, () -> reload(60));
    }

    private void reload(int left) {
        if (world.isChunkLoaded(X >> 4, Z >> 4)) {
            check(left > 0, "区块未卸载");
            later(5, () -> reload(left - 1));
            return;
        }
        world.addPluginChunkTicket(X >> 4, Z >> 4, plugin);
        later(10, this::destroy);
    }

    private void destroy() {
        var cart = cart();
        check(ManaPoolMinecart.mana(cart) == 90_000 && models() == 1, "重载后车内储量或池体数量错误");
        var source = DeviceChecks.place(pool.getLocation(), "mana_pool", ManaPoolController.class);
        var device = face(Direction.EAST);
        source.setMana(910_001);
        for (int i = 0; i < 92; i++) pulse(cart, device);
        check(ManaPoolMinecart.mana(cart) == 1_000_000 && source.mana() == 1 && device.comparatorSignal() == 15
                && !state("active"), "满车继续抽取、未停机或读数错误");
        player.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND_AXE));
        cart.setDamage(39.9);
        player.attack(cart);
        check(!cart.isValid() && models() == 0, "击打后车或池体残留");
        device.serverTick();
        check(device.comparatorSignal() == 0 && !state("active"), "无车时未归零");
        var recovered = collectDrop();
        check(recovered != null, "击打没有掉落魔力池矿车");
        var replacement = place(EquipmentSlot.OFF_HAND, recovered);
        check(ManaPoolMinecart.mana(replacement) == 0, "新车继承了旧车魔力");
        pulse(replacement, controller(pump, ManaPumpController.class));
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "minecraft:kill " + replacement.getUniqueId());
        check(!replacement.isValid() && models() == 0, "命令移除后有残留");
        collectDrop();
        plugin.getLogger().info("CE_ACCEPT MANA_PUMP 双向输送、红石、比较器、行驶、重载及掉落通过");
        cleanup();
        next.run();
    }

    private void checkProtection(ItemStack stack) {
        var guard = new Listener() {};
        Bukkit.getPluginManager().registerEvent(EntityPlaceEvent.class, guard, EventPriority.HIGH, (listener, event) -> {
            var place = (EntityPlaceEvent) event;
            if (place.getBlock().equals(rail)) place.setCancelled(true);
        }, plugin);
        try {
            player.getInventory().setItemInMainHand(stack.clone());
            new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, stack.clone(), rail, BlockFace.UP, EquipmentSlot.HAND).callEvent();
            check(player.getInventory().getItemInMainHand().equals(stack)
                    && world.getNearbyEntitiesByType(RideableMinecart.class, rail.getLocation().toCenterLocation(), 1).isEmpty(),
                    "放置被保护插件取消后仍然扣物品或生成矿车");
        } finally { HandlerList.unregisterAll(guard); }
    }

    private RideableMinecart place(EquipmentSlot hand, ItemStack stack) {
        var inventory = player.getInventory();
        inventory.setItem(hand, stack);
        new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, inventory.getItem(hand), rail, BlockFace.UP, hand).callEvent();
        var carts = world.getNearbyEntitiesByType(RideableMinecart.class, rail.getLocation().toCenterLocation(), 1);
        check(carts.size() == 1 && inventory.getItem(hand).isEmpty(), "放置未精确消耗一个物品或生成一辆车");
        var cart = carts.iterator().next();
        cartId = cart.getUniqueId();
        check(ManaPoolMinecart.mana(cart) == 0, "矿车缺少空车标记");
        return cart;
    }

    private RideableMinecart cart() {
        var found = world.getEntity(cartId);
        check(found instanceof RideableMinecart && found.isValid(), "原矿车丢失");
        return (RideableMinecart) found;
    }

    private ManaPumpController face(Direction dir) {
        if (!pump.isEmpty()) CraftEngineBlocks.remove(pump, false);
        var state = CraftEngineBlocks.byId(Key.of("botania:pump")).defaultState();
        state = ImmutableBlockState.with(state, state.<Direction>getProperty("facing"), dir);
        check(CraftEngineBlocks.place(pump.getLocation(), state, false), "放置魔力泵失败");
        return controller(pump, ManaPumpController.class);
    }

    private static <T> T controller(Block block, Class<T> type) {
        var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        var entity = BukkitAdaptor.adapt(block.getWorld()).storageWorld().getBlockEntityAtIfLoaded(pos);
        check(entity != null && entity.controller.get(type, 0) != null, "缺少控制器：" + type.getSimpleName());
        return entity.controller.get(type, 0);
    }

    private boolean state(String key) {
        var state = CraftEngineBlocks.getCustomBlockState(pump);
        return state.get(state.<Boolean>getProperty(key));
    }

    private static void pulse(RideableMinecart cart, ManaPumpController pump) {
        new VehicleUpdateEvent(cart).callEvent();
        pump.serverTick();
    }

    private long models() {
        return world.getNearbyEntitiesByType(ItemDisplay.class, rail.getLocation().toCenterLocation(), .8).stream()
                .filter(d -> BotaniaItems.isAny(d.getItemStack(), "botania:render/mana_pool", "botania:render/mana_pool_full")).count();
    }

    private ItemStack collectDrop() {
        ItemStack result = null;
        for (var item : world.getNearbyEntitiesByType(Item.class, rail.getLocation().toCenterLocation(), 2)) {
            var stack = item.getItemStack();
            check(stack.getType() != Material.MINECART, "额外掉落原版矿车");
            if (BotaniaItems.isAny(stack, ManaPoolMinecart.ITEM)) {
                check(result == null && stack.getAmount() == 1, "重复掉落魔力池矿车");
                result = stack.clone();
                item.remove();
            }
        }
        return result;
    }

    private void later(int ticks, Runnable action) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try { action.run(); }
            catch (Throwable error) {
                cleanup();
                failure.accept("魔力泵验收失败：" + error);
            }
        }, ticks);
    }

    private void cleanup() {
        if (cartId != null && world.getEntity(cartId) instanceof RideableMinecart cart) cart.remove();
        for (var block : new Block[]{pump, pool}) if (!block.isEmpty()) CraftEngineBlocks.remove(block, false);
        for (var block : new Block[]{wire, comparator, power, wire.getRelative(BlockFace.DOWN), comparator.getRelative(BlockFace.DOWN)})
            block.setType(Material.AIR, false);
        for (int z = -4; z <= 4; z++) {
            rail.getRelative(0, 0, z).setType(Material.AIR, false);
            rail.getRelative(0, -1, z).setType(Material.AIR, false);
        }
        world.removePluginChunkTicket(X >> 4, Z >> 4, plugin);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
