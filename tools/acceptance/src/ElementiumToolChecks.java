package acceptance;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.bailanya.cebotania.armor.ArmorEffects;
import net.bailanya.cebotania.bauble.AuraRings;
import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.listener.ElementiumTools;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.ManaTablet;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

final class ElementiumToolChecks {
    static void run(World world) throws Exception {
        var player = TabletChecks.createPlayer(world);
        var center = world.getBlockAt(319, 156, 319);
        for (int x = 19; x <= 20; x++) for (int z = 19; z <= 20; z++) world.getChunkAt(x, z).load();
        var handle = player.getClass().getMethod("getHandle").invoke(player);
        handle.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(handle, 318.5, 156.0, 318.5);
        SnowflakeChecks.connect(player);
        BeltPendantChecks.clientLoaded(handle);
        var network = net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance();
        network.addFakePlayer(player);
        try {
            player.setGameMode(GameMode.SURVIVAL);
            var ingot = item("elementium_ingot");
            var twig = item("dreamwood_twig");
            var axe = craft(player, "axe", ingot,ingot,null, ingot,twig,null, null,twig,null);
            var shovel = craft(player, "shovel", ingot,null,null, twig,null,null, twig,null,null);
            var shears = craft(player, "shears", null,ingot,null, ingot,null,null, null,null,null);
            check(axe.getData(DataComponentTypes.WEAPON).itemDamagePerAttack() == 1, "axe weapon component");
            check(shears.getData(DataComponentTypes.MAX_DAMAGE) == 238 && shears.hasData(DataComponentTypes.CONSUMABLE), "shears components");
            var old = shears.clone();
            old.resetData(DataComponentTypes.CONSUMABLE);
            old.setData(DataComponentTypes.MAX_DAMAGE, 720);
            old.setData(DataComponentTypes.DAMAGE, 719);
            old.addUnsafeEnchantment(Enchantment.UNBREAKING, 2);
            check(ElementiumTools.refresh(old) && !ElementiumTools.refresh(old) && wear(old) == 237
                    && old.getEnchantmentLevel(Enchantment.UNBREAKING) == 2, "old shears migration");
            enchanting(player, axe);
            axe(player, axe);
            legacyBalance(player, axe);
            dig(player, center, shovel);
            shear(player, shears);
            for (var stack : List.of(axe, shovel, shears)) {
                player.getInventory().clear();
                var worn = stack.clone();
                worn.setData(DataComponentTypes.DAMAGE, 2);
                player.getInventory().setItem(8, worn);
                int cost = stack.getType() == Material.SHEARS ? 60 : 120;
                var gear = new BaubleEquipment();
                var tick = new ArmorEffects(Bukkit.getPluginManager().getPlugin("CeBotania"), gear, new AuraRings(gear));
                fund(player, cost - 1);
                tick.tick(player);
                check(wear(player.getInventory().getItem(8)) == 2 && balance(player) == cost - 1, "short repair " + stack.getType());
                fund(player, cost);
                tick.tick(player);
                check(wear(player.getInventory().getItem(8)) == 1 && balance(player) == 0, "repair " + stack.getType());
            }
        } finally {
            network.removeFakePlayer(player);
            SnowflakeChecks.disconnect(player);
        }
    }

    private static void enchanting(Player p, ItemStack axe) throws Exception {
        var table = p.getLocation().getBlock().getRelative(0, 0, -1);
        table.setType(Material.ENCHANTING_TABLE);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++)
            if (Math.max(Math.abs(x), Math.abs(z)) == 2) table.getRelative(x, 0, z).setType(Material.BOOKSHELF);
        var handle = p.getClass().getMethod("getHandle").invoke(p);
        try {
            p.setLevel(40);
            for (int seed = 1; seed <= 80; seed++) {
                p.setEnchantmentSeed(seed);
                var view = (org.bukkit.inventory.view.EnchantmentView)p.openEnchanting(table.getLocation(), true);
                var inv = view.getTopInventory();
                inv.setSecondary(new ItemStack(Material.LAPIS_LAZULI, 3));
                inv.setItem(axe.clone());
                var offers = view.getOffers();
                for (int button = 0; button < offers.length; button++) {
                    var offer = offers[button];
                    if (offer == null || offer.getEnchantment() != Enchantment.LOOTING) continue;
                    var menu = handle.getClass().getField("containerMenu").get(handle);
                    var clicked = menu.getClass().getMethod("clickMenuButton", Class.forName("net.minecraft.world.entity.player.Player"), int.class);
                    check((boolean)clicked.invoke(menu, handle, button)
                            && inv.getItem().getEnchantmentLevel(Enchantment.LOOTING) == offer.getEnchantmentLevel(),
                            "native enchanting preview/result seed=" + seed);
                    return;
                }
                inv.clear();
                p.closeInventory();
            }
            throw new IllegalStateException("Looting never offered");
        } finally {
            p.closeInventory();
            p.getInventory().clear();
            table.setType(Material.AIR);
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++)
                if (Math.max(Math.abs(x), Math.abs(z)) == 2) table.getRelative(x, 0, z).setType(Material.AIR);
        }
    }

    private static void axe(Player p, ItemStack axe) throws Exception {
        var inv = p.getInventory();
        var pos = p.getLocation().add(1,0,0);
        var target = pos.getWorld().spawn(pos, Cow.class);
        inv.setItemInMainHand(axe.clone());
        try {
            fund(p, 60);
            p.attack(target);
            check(balance(p) == 0 && wear(inv.getItemInMainHand()) == 0, "axe hit 60 mana");
            target.setNoDamageTicks(0);
            fund(p, 59);
            p.attack(target);
            check(balance(p) == 59 && wear(inv.getItemInMainHand()) == 1, "axe hit 1 wear");
        } finally { target.remove(); }
        // Force the extra loot roll above 100% so that the server test is reproducible.
        var forced = axe.clone();
        forced.addUnsafeEnchantment(Enchantment.LOOTING, 25);
        inv.setItemInMainHand(forced);
        var guard = new Listener() {};
        var drops = new ArrayList<Material>();
        Bukkit.getPluginManager().registerEvent(EntityDeathEvent.class, guard, EventPriority.MONITOR, (l, e) -> {
            for (var stack : ((EntityDeathEvent)e).getDrops()) drops.add(stack.getType());
        }, Bukkit.getPluginManager().getPlugin("CeBotaniaAcceptance"));
        try {
            for (var row : List.of(new Object[]{EntityType.STRAY, Material.SKELETON_SKULL},
                    new Object[]{EntityType.WITHER_SKELETON, Material.WITHER_SKELETON_SKULL},
                    new Object[]{EntityType.HUSK, Material.ZOMBIE_HEAD}, new Object[]{EntityType.PIGLIN_BRUTE, Material.PIGLIN_HEAD},
                    new Object[]{EntityType.CREEPER, Material.CREEPER_HEAD}, new Object[]{EntityType.ZOMBIFIED_PIGLIN, null})) {
                drops.clear();
                var mob = (LivingEntity) p.getWorld().spawnEntity(pos, (EntityType)row[0]);
                mob.damage(1000, p);
                check(mob.isDead() && (row[1] != null ? drops.contains(row[1]) : drops.stream().noneMatch(ElementiumToolChecks::head)),
                        "beheading " + row[0] + " drops=" + drops);
                mob.remove();
            }
            var victim = TabletChecks.createPlayer(p.getWorld());
            var victimHandle = victim.getClass().getMethod("getHandle").invoke(victim);
            victimHandle.getClass().getMethod("setPos", double.class, double.class, double.class)
                    .invoke(victimHandle, pos.getX(), pos.getY(), pos.getZ());
            SnowflakeChecks.connect(victim);
            BeltPendantChecks.clientLoaded(victimHandle);
            var network = net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance();
            network.addFakePlayer(victim);
            boolean[] profile = {false};
            Bukkit.getPluginManager().registerEvent(org.bukkit.event.entity.PlayerDeathEvent.class, guard, EventPriority.MONITOR, (l,e) -> {
                if (!(e instanceof org.bukkit.event.entity.PlayerDeathEvent death)) return;
                profile[0] = death.getDrops().stream().filter(s -> s.getType() == Material.PLAYER_HEAD)
                        .map(s -> ((org.bukkit.inventory.meta.SkullMeta)s.getItemMeta()).getPlayerProfile())
                        .anyMatch(owner -> owner != null && victim.getUniqueId().equals(owner.getId()));
            }, Bukkit.getPluginManager().getPlugin("CeBotaniaAcceptance"));
            try {
                victim.setGameMode(GameMode.SURVIVAL);
                victim.damage(1000, p);
                check(profile[0], "victim head profile hp=" + victim.getHealth() + " killer=" + victim.getKiller() + " drops=" + drops);
            } finally {
                network.removeFakePlayer(victim);
                SnowflakeChecks.disconnect(victim);
            }
            inv.setItemInOffHand(forced);
            var ordinary = new ItemStack(Material.IRON_AXE);
            ordinary.addUnsafeEnchantment(Enchantment.LOOTING, 25);
            inv.setItemInMainHand(ordinary);
            drops.clear();
            p.getWorld().spawn(pos, Creeper.class).damage(1000, p);
            check(!drops.contains(Material.CREEPER_HEAD), "offhand axe");
        } finally {
            HandlerList.unregisterAll(guard);
            inv.clear();
        }
    }

    private static void legacyBalance(Player p, ItemStack axe) {
        var old = axe.clone();
        var plugin = (net.bailanya.cebotania.CeBotaniaPlugin)Bukkit.getPluginManager().getPlugin("CeBotania");
        old.editMeta(m -> m.getPersistentDataContainer().set(new NamespacedKey(plugin, "stored_mana"),
                org.bukkit.persistence.PersistentDataType.LONG, 45L));
        var inv = p.getInventory();
        inv.setItemInMainHand(old);
        fund(p, 14);
        p.damageItemStack(EquipmentSlot.HAND, 1);
        check(wear(inv.getItemInMainHand()) == 1 && plugin.manaRepair().stored(inv.getItemInMainHand()) == 45
                && balance(p) == 14, "insufficient combined legacy balance");
        fund(p, 15);
        p.damageItemStack(EquipmentSlot.HAND, 1);
        check(wear(inv.getItemInMainHand()) == 1 && plugin.manaRepair().stored(inv.getItemInMainHand()) == 0
                && balance(p) == 0 && plugin.manaRepair().charge(inv.getItemInMainHand(), 60) == 0,
                "legacy tool debit");
        inv.clear();
    }

    private static void dig(Player p, Block center, ItemStack shovel) {
        var inv = p.getInventory();
        inv.setItemInMainHand(shovel.clone());
        var allowed = List.of(center, center.getRelative(1,12,1), center.getRelative(0,-12,0));
        var excluded = List.of(center.getRelative(-1,0,0), center.getRelative(0,0,-1),
                center.getRelative(0,13,0), center.getRelative(0,-13,0), center.getRelative(2,0,0));
        var protectedBlock = center.getRelative(1,1,0);
        var gravel = center.getRelative(0,1,1);
        for (var b : allowed) b.setType(Material.SAND, false);
        for (var b : excluded) b.setType(Material.SAND, false);
        protectedBlock.setType(Material.SAND, false);
        gravel.setType(Material.GRAVEL, false);
        var guard = new Listener() {};
        Bukkit.getPluginManager().registerEvent(BlockBreakEvent.class, guard, EventPriority.HIGH, (l, e) -> {
            var event = (BlockBreakEvent)e;
            if (event.getBlock().equals(protectedBlock)) event.setCancelled(true);
        }, Bukkit.getPluginManager().getPlugin("CeBotaniaAcceptance"));
        try {
            fund(p, 179);
            p.setSneaking(true);
            check(p.breakBlock(center) && allowed.stream().allMatch(b -> b.getType().isAir())
                    && excluded.stream().allMatch(b -> b.getType() == Material.SAND)
                    && protectedBlock.getType() == Material.SAND && gravel.getType() == Material.GRAVEL,
                    "shovel limits, matching material or protection");
            check(balance(p) == 59 && wear(inv.getItemInMainHand()) == 1, "shovel mana/wear " + balance(p) + "/" + wear(inv.getItemInMainHand()));
            int sand = 0;
            for (var entity : p.getWorld().getNearbyEntities(center.getLocation(), 3, 14, 3))
                if (entity instanceof Item drop && drop.getItemStack().getType() == Material.SAND) sand += drop.getItemStack().getAmount();
            check(sand == 3, "shovel drops " + sand);
            for (var unaffected : List.of(Material.DIRT, Material.SUSPICIOUS_SAND, Material.SUSPICIOUS_GRAVEL)) {
                center.setType(unaffected, false);
                var neighbor = center.getRelative(0,1,0);
                neighbor.setType(unaffected, false);
                check(p.breakBlock(center) && neighbor.getType() == unaffected, "unexpected expansion for " + unaffected);
                neighbor.setType(Material.AIR, false);
            }
        } finally {
            HandlerList.unregisterAll(guard);
            for (var b : excluded) b.setType(Material.AIR, false);
            protectedBlock.setType(Material.AIR, false);
            gravel.setType(Material.AIR, false);
            p.setSneaking(false);
            inv.clear();
        }
    }

    private static void shear(Player p, ItemStack shears) throws Exception {
        var pos = p.getLocation();
        var world = p.getWorld();
        var corner = world.spawn(pos.clone().add(11.9,0,11.9), Sheep.class);
        var second = world.spawn(pos.clone().add(2,0,0), Sheep.class);
        var outside = world.spawn(pos.clone().add(12.7,0,0), Sheep.class);
        var baby = world.spawn(pos.clone().add(1,0,0), Sheep.class);
        baby.setBaby();
        var all = List.of(corner, second, outside, baby);
        for (var s : all) s.setColor(DyeColor.MAGENTA);
        var inv = p.getInventory();
        inv.setItemInOffHand(shears.clone());
        var guard = new Listener() {};
        boolean[] cancel = {true};
        Bukkit.getPluginManager().registerEvent(PlayerShearEntityEvent.class, guard, EventPriority.NORMAL, (l,e) -> {
            var event = (PlayerShearEntityEvent)e;
            check(event.getHand() == EquipmentSlot.OFF_HAND && BotaniaItems.isAny(event.getItem(), ElementiumTools.SHEARS), "shearing hand");
            if (cancel[0]) event.setCancelled(true);
        }, Bukkit.getPluginManager().getPlugin("CeBotaniaAcceptance"));
        try {
            var handle = p.getClass().getMethod("getHandle").invoke(p);
            var listener = handle.getClass().getField("connection").get(handle);
            var type = Class.forName("net.minecraft.network.protocol.game.ServerboundUseItemPacket");
            var hand = Class.forName("net.minecraft.world.InteractionHand");
            var packet = type.getConstructor(hand, int.class, float.class, float.class, long.class)
                    .newInstance(hand.getField("OFF_HAND").get(null), 1, p.getYaw(), p.getPitch(), System.currentTimeMillis());
            listener.getClass().getMethod("handleUseItem", type).invoke(listener, packet);
            check(p.hasActiveItem() && p.getActiveItemRemainingTime() == 72000, "shears did not start");
            fund(p, 30);
            pulse(p, 0);
            pulse(p, 4);
            check(!corner.isSheared() && !second.isSheared(), "sheared early");
            pulse(p, 5);
            check(!corner.isSheared() && !second.isSheared() && balance(p) == 30, "cancelled shearing");
            cancel[0] = false;
            pulse(p, 10);
            check(corner.isSheared() != second.isSheared() && balance(p) == 0 && wear(inv.getItemInOffHand()) == 0, "one per five ticks");
            fund(p, 29);
            pulse(p, 15);
            check(corner.isSheared() && second.isSheared() && !outside.isSheared() && !baby.isSheared()
                    && balance(p) == 29 && wear(inv.getItemInOffHand()) == 1, "shears bounds/cost");
            int wool = 0;
            for (var entity : world.getNearbyEntities(pos,14,2,14))
                if (entity instanceof Item drop && drop.getItemStack().getType() == Material.MAGENTA_WOOL) wool += drop.getItemStack().getAmount();
            check(wool >= 2 && wool <= 6, "wool drops " + wool);
            pulse(p, 20);
            check(wear(inv.getItemInOffHand()) == 1 && balance(p) == 29, "empty scan charged");
            p.clearActiveItem();
            second.setSheared(false);
            ElementiumTools.tickShears(p);
            check(!second.isSheared(), "release");
        } finally {
            p.clearActiveItem();
            HandlerList.unregisterAll(guard);
            all.forEach(Entity::remove);
            inv.clear();
        }
    }

    private static void pulse(Player p, int elapsed) {
        p.setActiveItemRemainingTime(72000 - elapsed);
        ElementiumTools.tickShears(p);
    }

    private static boolean head(Material m) { return m.name().endsWith("_HEAD") || m.name().endsWith("_SKULL"); }
    private static ItemStack item(String id) { return BotaniaItems.create("botania:" + id); }
    private static ItemStack craft(Player p, String name, ItemStack... grid) {
        var result = Bukkit.craftItem(grid, p.getWorld(), p);
        check(BotaniaItems.isAny(result, "botania:elementium_" + name), name + " recipe");
        return result;
    }
    private static int wear(ItemStack stack) { return stack.getDataOrDefault(DataComponentTypes.DAMAGE, 0); }
    private static long balance(Player p) { return ManaTablet.stored(p.getInventory().getItem(9)); }
    private static void fund(Player p, int mana) {
        var tablet = item("mana_tablet");
        ManaTablet.setStored(tablet, mana);
        p.getInventory().setItem(9, tablet);
    }
    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("Elementium tools: " + message);
    }
}
