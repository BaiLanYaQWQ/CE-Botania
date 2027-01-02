package acceptance;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.bailanya.cebotania.listener.TorchPickaxe;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockHitResult;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

final class PickaxeChecks {
    static void run(org.bukkit.World world) throws ReflectiveOperationException {
        // Leaves ServerBot intentionally bypasses cancelled placement; use an ordinary ServerPlayer.
        Player p = TabletChecks.createPlayer(world);
        var handle = p.getClass().getMethod("getHandle").invoke(p);
        var support = world.getBlockAt(185, 82, 184);
        support.getChunk().load();
        handle.getClass().getMethod("setPos", double.class, double.class, double.class).invoke(handle, 183.5, 82.0, 184.5);
        var channel = Class.forName("io.netty.channel.Channel", false, BukkitServerPlayer.class.getClassLoader());
        var cePlayer = BukkitServerPlayer.class.getConstructor(net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine.class, channel)
                .newInstance(net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine.instance(), null);
        cePlayer.setPlayer(p);
        support.setType(Material.OBSIDIAN);
        var inv = p.getInventory();
        try {
            p.setGameMode(GameMode.SURVIVAL);
            var elementium = pick("elementium_pickaxe");
            var mana = pick("manasteel_pick");
            check(mana.getData(DataComponentTypes.MAX_DAMAGE) == 300
                    && mana.getData(DataComponentTypes.ENCHANTABLE).value() == 20
                    && support.getDestroySpeed(mana, false) == 6.2f && support.isPreferredTool(mana)
                    && mana.getData(DataComponentTypes.TOOL).equals(elementium.getData(DataComponentTypes.TOOL)),
                    "魔力钢镐应按钻石等级采收黑曜石");
            check(elementium.getData(DataComponentTypes.MAX_DAMAGE) == 720
                    && elementium.getData(DataComponentTypes.ENCHANTABLE).value() == 20
                    && support.getDestroySpeed(elementium, false) == 6.2f && support.isPreferredTool(elementium), "diamond harvest/attributes");
            support.setType(Material.DIRT);
            check(support.getDestroySpeed(mana, false) == 1f, "魔力钢镐错误加速泥土");
            for (var name : List.of("manasteel_pick", "manasteel_axe", "manasteel_shovel", "manasteel_hoe",
                    "elementium_hoe", "terra_pick", "terra_axe")) {
                var legacy = BotaniaItems.create("botania:" + name);
                var correct = legacy.getData(DataComponentTypes.TOOL);
                float speed = name.startsWith("terra_") ? 9f : 6.2f;
                check(correct.defaultMiningSpeed() == 1f && correct.rules().size() == 2
                        && correct.rules().getLast().speed() == speed, "工具速度或规则错误 " + name);
                legacy.setData(DataComponentTypes.TOOL, io.papermc.paper.datacomponent.item.Tool.tool()
                        .defaultMiningSpeed(speed).damagePerBlock(1).addRule(correct.rules().getLast()).build());
                legacy.setData(DataComponentTypes.DAMAGE, 19);
                legacy.addUnsafeEnchantment(Enchantment.EFFICIENCY, 2);
                check(TorchPickaxe.refresh(legacy) && !TorchPickaxe.refresh(legacy)
                        && correct.equals(legacy.getData(DataComponentTypes.TOOL))
                        && legacy.getData(DataComponentTypes.DAMAGE) == 19 && legacy.getEnchantmentLevel(Enchantment.EFFICIENCY) == 2,
                        "旧工具升级未保留组件 " + name);
            }
            check(support.getDestroySpeed(elementium, false) == 1f, "non-pickaxe speed");
            var old = elementium.clone();
            old.resetData(DataComponentTypes.MAX_DAMAGE);
            old.resetData(DataComponentTypes.TOOL);
            old.resetData(DataComponentTypes.ENCHANTABLE);
            old.resetData(DataComponentTypes.USE_COOLDOWN);
            old.setData(DataComponentTypes.DAMAGE, 97);
            old.addUnsafeEnchantment(Enchantment.SILK_TOUCH, 1);
            check(TorchPickaxe.refresh(old) && !TorchPickaxe.refresh(old) && old.getData(DataComponentTypes.MAX_DAMAGE) == 720
                    && old.getData(DataComponentTypes.DAMAGE) == 97 && old.containsEnchantment(Enchantment.SILK_TOUCH)
                    && old.getData(DataComponentTypes.TOOL).equals(elementium.getData(DataComponentTypes.TOOL)), "legacy pick migration");
            var glass = pick("glass_pickaxe");
            check(glass.getData(DataComponentTypes.MAX_DAMAGE) == 125 && glass.getData(DataComponentTypes.ENCHANTABLE).value() == 10
                    && support.getDestroySpeed(glass, false) == 1f && glass.isRepairableBy(new ItemStack(Material.GLASS))
                    && !glass.isRepairableBy(new ItemStack(Material.IRON_INGOT)), "vitreous attributes/repair");
            support.setType(Material.IRON_ORE);
            check(support.getDestroySpeed(glass, false) == 4.8f && !support.isPreferredTool(glass), "wooden harvest tier");
            inv.setItemInMainHand(glass);
            for (Material type : List.of(Material.GLASS, Material.RED_STAINED_GLASS, Material.BLUE_STAINED_GLASS_PANE, Material.TINTED_GLASS))
                check(drops(p, support, type).equals(List.of(type)), "glass-specific silk touch " + type);
            check(drops(p, support, Material.STONE).equals(List.of(Material.COBBLESTONE))
                    && !inv.getItemInMainHand().containsEnchantment(Enchantment.SILK_TOUCH), "silk leaked to stone");
            var cancelDrop = new Listener() {};
            Bukkit.getPluginManager().registerEvent(org.bukkit.event.block.BlockDropItemEvent.class, cancelDrop, EventPriority.HIGH,
                    (l, e) -> ((org.bukkit.event.block.BlockDropItemEvent)e).setCancelled(true),
                    Bukkit.getPluginManager().getPlugin("CeBotaniaAcceptance"));
            try {
                check(drops(p, support, Material.GLASS).isEmpty(), "cancelled glass drops");
            } finally {
                HandlerList.unregisterAll(cancelDrop);
            }
            var lastGlass = glass.clone();
            lastGlass.setData(DataComponentTypes.DAMAGE, 124);
            inv.setItemInMainHand(lastGlass);
            check(drops(p, support, Material.GLASS_PANE).equals(List.of(Material.GLASS_PANE)) && inv.getItemInMainHand().isEmpty(),
                    "glass on last use");
            var worn = glass.clone();
            worn.resetData(DataComponentTypes.MAX_DAMAGE);
            worn.resetData(DataComponentTypes.ENCHANTABLE);
            worn.resetData(DataComponentTypes.TOOL);
            worn.setData(DataComponentTypes.DAMAGE, 179);
            check(TorchPickaxe.refresh(worn) && worn.getData(DataComponentTypes.DAMAGE) == 124, "old worn glass pick");
            var tablet = BotaniaItems.create("botania:mana_tablet");
            net.bailanya.cebotania.platform.ManaTablet.setStored(tablet, 160);
            inv.setItem(10, tablet);
            inv.setItemInMainHand(glass);
            check(drops(p, support, Material.GLASS).equals(List.of(Material.GLASS))
                    && net.bailanya.cebotania.platform.ManaTablet.stored(inv.getItem(10)) == 0
                    && inv.getItemInMainHand().getDataOrDefault(DataComponentTypes.DAMAGE, 0) == 0, "160 mana per use");
            inv.clear();
            support.setType(Material.STONE);
            inv.setItemInMainHand(mana);
            inv.setItem(13, new ItemStack(Material.SOUL_TORCH, 2));
            inv.setItem(14, new ItemStack(Material.REDSTONE_TORCH, 3));
            check(use(cePlayer, support, Direction.UP, false) && support.getRelative(BlockFace.UP).getType() == Material.SOUL_TORCH
                    && inv.getItem(13).getAmount() == 1 && inv.getItem(14).getAmount() == 3
                    && p.getCooldown(mana) == 5 && p.getCooldown(elementium) == 0 && mana.equals(inv.getItemInMainHand()), "torch order, cooldown and pick integrity");
            check(!use(cePlayer, support, Direction.EAST, false), "cooldown did not suppress second placement");
            p.setCooldown(mana, 0);
            inv.setItemInOffHand(new ItemStack(Material.COBBLESTONE));
            check(!use(cePlayer, support, Direction.EAST, false) && inv.getItem(13).getAmount() == 1, "offhand block priority");
            inv.setItemInOffHand(null);
            support.getRelative(BlockFace.UP).setType(Material.AIR);
            var guard = new Listener() {};
            boolean[] intercepted = {false};
            Bukkit.getPluginManager().registerEvent(BlockPlaceEvent.class, guard, EventPriority.HIGH, (l, e) -> {
                var place = (BlockPlaceEvent)e;
                if (place.getPlayer().equals(p)) {
                    intercepted[0] = true;
                    place.setCancelled(true);
                }
            }, Bukkit.getPluginManager().getPlugin("CeBotaniaAcceptance"));
            try {
                check(!use(cePlayer, support, Direction.UP, false) && intercepted[0]
                        && support.getRelative(BlockFace.UP).isEmpty() && inv.getItem(13).getAmount() == 1
                        && inv.getItem(14).getAmount() == 3 && p.getCooldown(mana) == 0, "cancelled placement");
            } finally {
                HandlerList.unregisterAll(guard);
            }
            inv.setItemInOffHand(elementium);
            inv.setItem(13, null);
            var east = support.getRelative(BlockFace.EAST);
            check(use(cePlayer, support, Direction.EAST, true) && east.getType() == Material.REDSTONE_WALL_TORCH
                    && ((Directional)east.getBlockData()).getFacing() == BlockFace.EAST
                    && elementium.equals(inv.getItemInOffHand()) && inv.getItem(14).getAmount() == 2, "elementium offhand wall torch");
            inv.setItemInOffHand(null);
            p.setGameMode(GameMode.CREATIVE);
            check(use(cePlayer, support, Direction.UP, false) && inv.getItem(14).getAmount() == 2, "creative torch consumption");
            p.setGameMode(GameMode.SURVIVAL);
            inv.clear();
            east.setType(Material.AIR);
            support.getRelative(BlockFace.UP).setType(Material.AIR);
            inv.setItemInMainHand(elementium);
            for (boolean sneak : new boolean[]{false, true}) {
                p.setSneaking(sneak);
                check(drops(p, support, Material.STONE).isEmpty(), "cobblestone disposal");
                check(drops(p, support, Material.RED_SAND).isEmpty(), "nested sand tag");
                check(drops(p, support, Material.GRANITE).equals(sneak ? List.of(Material.GRANITE) : List.of()), "semi-disposable granite");
                check(drops(p, support, Material.DIAMOND_ORE).equals(List.of(Material.DIAMOND)), "diamond retained");
            }
            inv.setItemInMainHand(old);
            check(drops(p, support, Material.STONE).equals(List.of(Material.STONE)), "sneaking silk stone");
            p.setSneaking(false);
            check(drops(p, support, Material.STONE).isEmpty(), "standing silk stone");
            var last = elementium.clone();
            last.setData(DataComponentTypes.DAMAGE, 719);
            inv.setItemInMainHand(last);
            check(drops(p, support, Material.STONE).isEmpty() && inv.getItemInMainHand().isEmpty(), "filter on final durability");
            inv.setItemInMainHand(elementium);
            support.setType(Material.CHEST);
            ((org.bukkit.block.Chest)support.getState()).getBlockInventory().setItem(0, new ItemStack(Material.COBBLESTONE, 17));
            check(p.breakBlock(support), "chest break");
            int stored = 0;
            for (Item drop : support.getWorld().getNearbyEntitiesByType(Item.class, support.getLocation().add(.5,.5,.5), 1.5)) {
                if (drop.getItemStack().getType() == Material.COBBLESTONE) stored += drop.getItemStack().getAmount();
                drop.remove();
            }
            check(stored == 17, "container contents retained");
            inv.setItemInMainHand(mana);
            check(drops(p, support, Material.STONE).equals(List.of(Material.COBBLESTONE)), "other pick unaffected");
        } finally {
            p.setSneaking(false);
            inv.clear();
            support.getRelative(BlockFace.EAST).setType(Material.AIR);
            support.getRelative(BlockFace.UP).setType(Material.AIR);
            support.setType(Material.AIR);
        }
    }

    private static boolean use(BukkitServerPlayer ce, Block block, Direction face, boolean offhand) {
        var player = ce.platformPlayer();
        var stack = offhand ? player.getInventory().getItemInOffHand() : player.getInventory().getItemInMainHand();
        var hit = new BlockHitResult(new Vec3d(block.getX() + .5, block.getY() + .5, block.getZ() + .5),
                face, new BlockPos(block.getX(), block.getY(), block.getZ()), false);
        var ctx = new UseOnContext(BukkitAdaptor.adapt(block.getWorld()), ce,
                offhand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, BukkitAdaptor.adapt(stack), hit);
        return CraftEngineItems.byItemStack(stack).behavior().useOnBlock(ctx).success();
    }

    private static List<Material> drops(Player player, Block block, Material material) {
        block.setType(material, false);
        check(player.breakBlock(block), "could not mine " + material);
        List<Material> result = new ArrayList<>();
        for (Item entity : block.getWorld().getNearbyEntitiesByType(Item.class, block.getLocation().add(.5,.5,.5), 1.25)) {
            for (int i = 0; i < entity.getItemStack().getAmount(); i++) result.add(entity.getItemStack().getType());
            entity.remove();
        }
        return result;
    }

    private static ItemStack pick(String id) { return BotaniaItems.create("botania:" + id); }
    private static void check(boolean value, String reason) {
        if (!value) throw new IllegalStateException("Pickaxe check failed: " + reason);
    }
}
