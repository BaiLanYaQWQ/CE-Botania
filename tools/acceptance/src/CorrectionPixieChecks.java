package acceptance;

import net.bailanya.cebotania.armor.ArmorEffects;
import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.CorrectionRing;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;

final class CorrectionPixieChecks {
    static void run(World world) throws ReflectiveOperationException {
        var player = TabletChecks.createPlayer(world);
        var equipment = new BaubleEquipment();
        var inv = player.getInventory();
        inv.setItem(9, BotaniaItems.create(BaubleEquipment.CORRECTION_RING));
        inv.setItem(10, BotaniaItems.create(BaubleEquipment.PIXIE_RING));
        menu(player, 9, 10);
        check(equipment.hasEquipped(player, BaubleEquipment.CORRECTION_RING)
                && equipment.hasEquipped(player, BaubleEquipment.PIXIE_RING), "mixed menu equip");

        var effects = Arrays.stream(EntityDamageByEntityEvent.getHandlerList().getRegisteredListeners())
                .map(listener -> listener.getListener()).filter(ArmorEffects.class::isInstance)
                .map(ArmorEffects.class::cast).findFirst().orElseThrow();
        check(effects.pixieChance(player) == .25, "one ring");
        inv.setHelmet(item("elementium_helmet"));
        inv.setChestplate(item("elementium_chestplate"));
        inv.setLeggings(item("elementium_leggings"));
        inv.setBoots(item("elementium_boots"));
        inv.setItemInMainHand(item("elementium_sword"));
        check(effects.pixieChance(player) == .82, "ring with armour and sword");
        menu(player, 3);
        inv.setItem(9, item("pixie_ring"));
        menu(player, 9);
        check(effects.pixieChance(player) == 1, "two rings with armour and sword");
        var target = world.spawn(world.getSpawnLocation(), org.bukkit.entity.Husk.class, mob -> mob.setAI(false));
        var source = org.bukkit.damage.DamageSource.builder(org.bukkit.damage.DamageType.MOB_ATTACK)
                .withCausingEntity(target).withDirectEntity(target).build();
        var spawns = new java.util.ArrayList<org.bukkit.entity.Bat>();
        var listener = new org.bukkit.event.Listener() {};
        Bukkit.getPluginManager().registerEvent(org.bukkit.event.entity.CreatureSpawnEvent.class, listener,
                org.bukkit.event.EventPriority.MONITOR, (l, event) -> {
                    if (((org.bukkit.event.entity.CreatureSpawnEvent) event).getEntity() instanceof org.bukkit.entity.Bat bat) spawns.add(bat);
                }, Bukkit.getPluginManager().getPlugin("CeBotaniaAcceptance"), true);
        try {
            new EntityDamageByEntityEvent(target, player, org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK, source, 1).callEvent();
            check(spawns.size() == 1, "guaranteed single pixie at cap");
            menu(player, 3);
            check(effects.pixieChance(player) == .82, "one pixie removed");
            menu(player, 5);
            check(effects.pixieChance(player) == .57, "only equipment bonus remains");
            inv.clear();
            check(effects.pixieChance(player) == 0, "all bonuses removed");
            new EntityDamageByEntityEvent(target, player, org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK, source, 1).callEvent();
            check(spawns.size() == 1, "pixie after removal");
        } finally {
            org.bukkit.event.HandlerList.unregisterAll(listener);
            spawns.forEach(org.bukkit.entity.Entity::remove);
            target.remove();
        }

        inv.setItem(9, item("swap_ring"));
        menu(player, 9);
        var nativePlayer = player.getClass().getMethod("getHandle").invoke(player);
        var targetBlock = world.getBlockAt(154, 85, 158);
        targetBlock.getChunk().load();
        var original = targetBlock.getBlockData();
        nativePlayer.getClass().getMethod("setPos", double.class, double.class, double.class)
                .invoke(nativePlayer, 154.5, 84.0, 155.5);
        player.setRotation(0f, 0f);
        var plugin = (net.bailanya.cebotania.CeBotaniaPlugin) Bukkit.getPluginManager().getPlugin("CeBotania");
        var ring = new CorrectionRing(equipment, plugin.manaRepair());
        try {
            targetBlock.setType(Material.STONE, false);
            var shovel = item("manasteel_shovel");
            shovel.editMeta(meta -> meta.displayName(net.kyori.adventure.text.Component.text("probe shovel")));
            var pick = item("elementium_pickaxe");
            pick.addUnsafeEnchantment(Enchantment.EFFICIENCY, 2);
            pick.setData(io.papermc.paper.datacomponent.DataComponentTypes.DAMAGE, 12);
            inv.setHeldItemSlot(4);
            for (int slot = 0; slot < 36; slot++) inv.setItem(slot, new ItemStack(Material.COBBLESTONE, 32));
            inv.setItem(4, shovel);
            inv.setItem(11, item("manasteel_pick"));
            inv.setItem(17, pick);
            inv.setItem(20, pick.clone());
            inv.setItem(5, new ItemStack(Material.NETHERITE_PICKAXE));
            ItemStack[] expected = inv.getContents();
            ring.tick(player);
            check(Arrays.equals(expected, inv.getContents()), "idle tool swap");
            mine(nativePlayer, targetBlock, "START_DESTROY_BLOCK");
            ring.tick(player);
            expected[4] = pick;
            expected[17] = shovel;
            check(Arrays.equals(expected, inv.getContents()), "full inventory, exact swap, tie or metadata");
            ring.tick(player);
            check(Arrays.equals(expected, inv.getContents()), "equal priority churn");
            var low = item("terra_pick");
            low.addUnsafeEnchantment(Enchantment.EFFICIENCY, 5);
            var ranked = item("terra_pick");
            var storedMana = new org.bukkit.NamespacedKey(plugin, "stored_mana");
            ranked.editPersistentDataContainer(data -> data.set(storedMana, org.bukkit.persistence.PersistentDataType.LONG, 9_999L));
            inv.setItem(4, low);
            inv.setItem(21, ranked);
            ring.tick(player);
            check(low.equals(inv.getItemInMainHand()), "efficiency tie-break below rank threshold");
            ranked.editPersistentDataContainer(data -> data.set(storedMana, org.bukkit.persistence.PersistentDataType.LONG, 10_000L));
            inv.setItem(21, ranked);
            ring.tick(player);
            check(ranked.equals(inv.getItemInMainHand()) && low.equals(inv.getItem(21)), "rank before efficiency at threshold");
            inv.setItem(21, null);
            mine(nativePlayer, targetBlock, "ABORT_DESTROY_BLOCK");
            inv.setItem(4, shovel);
            inv.setItem(17, pick);
            ring.tick(player);
            check(shovel.equals(inv.getItemInMainHand()), "aborted mining");
            inv.setItem(4, new ItemStack(Material.IRON_SHOVEL));
            mine(nativePlayer, targetBlock, "START_DESTROY_BLOCK");
            ring.tick(player);
            check(inv.getItemInMainHand().getType() == Material.IRON_SHOVEL, "vanilla main hand swapped");
            mine(nativePlayer, targetBlock, "ABORT_DESTROY_BLOCK");
            targetBlock.setType(Material.AIR, false);
            check(CraftEngineBlocks.place(targetBlock.getLocation(), Key.of("botania:mana_glass"), false), "CE glass placement");
            inv.setItem(4, shovel);
            inv.setItemInOffHand(item("glass_pickaxe"));
            // Start on stone, then aim at the CE block while the native destroy flag is active.
            var stone = targetBlock.getRelative(1, 0, 0);
            var saved = stone.getBlockData();
            try {
                stone.setType(Material.STONE, false);
                mine(nativePlayer, stone, "START_DESTROY_BLOCK");
                ring.tick(player);
                check(item("glass_pickaxe").equals(inv.getItemInMainHand()) && shovel.equals(inv.getItemInOffHand()), "CE glass priority and offhand swap");
                inv.setItem(9, null);
                menu(player, 3);
                check(!equipment.hasEquipped(player, BaubleEquipment.CORRECTION_RING), "menu removal");
                inv.setItemInMainHand(shovel);
                ring.tick(player);
                check(shovel.equals(inv.getItemInMainHand()), "swapped while unequipped");
                mine(nativePlayer, stone, "ABORT_DESTROY_BLOCK");
            } finally {
                stone.setBlockData(saved, false);
            }
        } finally {
            targetBlock.setBlockData(original, false);
        }
    }

    private static void mine(Object player, Block block, String actionName) throws ReflectiveOperationException {
        var mode = player.getClass().getField("gameMode").get(player);
        var pos = Class.forName("net.minecraft.core.BlockPos");
        var action = Class.forName("net.minecraft.network.protocol.game.ServerboundPlayerActionPacket$Action");
        var face = Class.forName("net.minecraft.core.Direction");
        mode.getClass().getMethod("handleBlockBreakAction", pos, action, face, int.class, int.class)
                .invoke(mode, pos.getConstructor(int.class, int.class, int.class).newInstance(block.getX(), block.getY(), block.getZ()),
                        action.getField(actionName).get(null), face.getField("NORTH").get(null), block.getWorld().getMaxHeight(), 0);
    }

    private static void menu(Player player, int... slots) {
        check(Bukkit.dispatchCommand(player, "baubles"), "open menu");
        for (int slot : slots) {
            var click = new InventoryClickEvent(player.getOpenInventory(), InventoryType.SlotType.CONTAINER,
                    slot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
            click.callEvent();
            check(click.isCancelled(), "menu click " + slot);
        }
        player.closeInventory();
    }

    private static ItemStack item(String path) { return BotaniaItems.create("botania:" + path); }
    private static void check(boolean condition, String step) {
        if (!condition) throw new IllegalStateException("Correction/pixie check failed: " + step);
    }
}
