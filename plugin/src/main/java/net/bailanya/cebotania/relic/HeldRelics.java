package net.bailanya.cebotania.relic;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.BaubleMana;
import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.GameEvent;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

public final class HeldRelics implements Listener {
    private final BaubleEquipment equipment;
    private final KingsKey key;

    public HeldRelics(BaubleEquipment equipment) {
        this.equipment = equipment;
        this.key = new KingsKey(equipment);
    }

    public void tickWeapons() {
        key.tick();
    }

    public void close() {
        key.close();
    }

    private static boolean usable(String id) {
        return RelicDice.FRUIT.equals(id) || RelicDice.EYE.equals(id) || RelicDice.KEY.equals(id);
    }

    private static NamespacedKey destination(Player player) {
        return new NamespacedKey("cebotania", "flugel_" + player.getWorld().getUID());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void use(PlayerInteractEvent event) {
        var player = event.getPlayer();
        var hand = event.getHand();
        if (hand == null || player.getGameMode() == GameMode.SPECTATOR || !event.getAction().isRightClick()
                || event.useItemInHand() == Event.Result.DENY) return;
        var item = player.getInventory().getItem(hand);
        String id = BotaniaItems.idOf(event.getItem());
        if (!usable(id) || !item.isSimilar(event.getItem())) return;
        var block = event.getClickedBlock();
        if (block != null && event.useInteractedBlock() == Event.Result.DENY) return;
        if (block != null && !player.isSneaking() && block.getType().isInteractable()) return;
        event.setCancelled(true);
        if (RelicDice.owner(item) != null && !RelicDice.isOwnedBy(item, player)) return;
        // Copies already in inventories before 1.0.7 could be stacked plain paper.
        // Upgrade the held copy, leaving the rest available to split and bind individually.
        var rest = item.getAmount() > 1 ? item.asQuantity(item.getAmount() - 1) : null;
        item = item.asOne();
        prepare(item, id, player);
        player.getInventory().setItem(hand, item);
        if (rest != null) {
            player.getInventory().addItem(rest).values().forEach(extra -> player.getWorld().dropItem(player.getLocation(), extra));
        }
        if (RelicDice.EYE.equals(id) && player.isSneaking() && block != null) {
            item.editPersistentDataContainer(data -> data.set(destination(player), PersistentDataType.INTEGER_ARRAY,
                    new int[]{block.getX(), block.getY(), block.getZ()}));
            player.getInventory().setItem(hand, item);
            player.sendActionBar(net.kyori.adventure.text.Component.text("已绑定 " + block.getX() + ", " + block.getY() + ", " + block.getZ()));
            player.getWorld().playSound(block.getLocation(), "botania:flugel_eye_bind", 1, 1);
            return;
        }
        if (player.hasActiveItem() || (RelicDice.FRUIT.equals(id) && !hungry(player))) return;
        if (RelicDice.KEY.equals(id)) {
            key.begin(player, item);
            player.getInventory().setItem(hand, item);
        }
        player.startUsingItem(hand);
    }

    private static void prepare(ItemStack item, String id, Player player) {
        if (!item.hasData(DataComponentTypes.CONSUMABLE)) {
            var fresh = BotaniaItems.create(id);
            if (fresh != null && fresh.hasData(DataComponentTypes.CONSUMABLE)) {
                item.setData(DataComponentTypes.CONSUMABLE, fresh.getData(DataComponentTypes.CONSUMABLE));
                item.setData(DataComponentTypes.MAX_STACK_SIZE, 1);
            }
        }
        if (RelicDice.FRUIT.equals(id)) {
            var name = item.getItemMeta().customName();
            boolean boot = name != null && net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                    .plainText().serialize(name).trim().equalsIgnoreCase("das boot");
            var animation = boot ? ItemUseAnimation.DRINK : ItemUseAnimation.EAT;
            var use = item.getData(DataComponentTypes.CONSUMABLE);
            if (use != null && use.animation() != animation)
                item.setData(DataComponentTypes.CONSUMABLE, use.toBuilder().animation(animation));
            var model = new NamespacedKey("botania", boot ? "dasboot" : "infinite_fruit");
            if (!model.equals(item.getData(DataComponentTypes.ITEM_MODEL)))
                item.setData(DataComponentTypes.ITEM_MODEL, model);
        }
        RelicDice.bindIfUnowned(item, player);
    }

    private static boolean hungry(Player player) {
        return player.getFoodLevel() < 20 || player.getGameMode() == GameMode.CREATIVE;
    }

    public void tick(Player player) {
        if (!player.hasActiveItem() || player.isDead() || player.getGameMode() == GameMode.SPECTATOR) return;
        var item = player.getActiveItem();
        String id = BotaniaItems.idOf(item);
        if (!usable(id) || !RelicDice.isOwnedBy(item, player)) return;
        if (RelicDice.KEY.equals(id)) {
            key.charge(player, player.getInventory().getItem(player.getActiveItemHand()));
        } else if (RelicDice.FRUIT.equals(id) && BaubleMana.request(player, equipment, 500, true)) {
            int remaining = player.getActiveItemRemainingTime();
            if (remaining % 5 == 0) {
                player.setFoodLevel(Math.min(20, player.getFoodLevel() + 2));
                player.setSaturation(Math.min(player.getFoodLevel(), player.getSaturation() + 9.6f));
                player.getWorld().sendGameEvent(player, GameEvent.EAT, player.getLocation().toVector());
                player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_EAT, .55f, 1);
                if (remaining == 5 && hungry(player)) player.setActiveItemRemainingTime(20);
            }
        } else if (RelicDice.EYE.equals(id)) {
            player.getWorld().spawnParticle(Particle.PORTAL, player.getLocation().add(0, 1, 0), 2, .3, .4, .3, .04);
        }
    }

    @EventHandler
    public void release(PlayerStopUsingItemEvent event) {
        if (!BotaniaItems.isAny(event.getItem(), RelicDice.KEY)) return;
        var player = event.getPlayer();
        var inventory = player.getInventory();
        var hand = player.getActiveItemHand();
        var held = inventory.getItem(hand);
        if (held.isSimilar(event.getItem()) && KingsKey.release(held)) inventory.setItem(hand, held);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void finish(PlayerItemConsumeEvent event) {
        String id = BotaniaItems.idOf(event.getItem());
        if (!usable(id)) return;
        event.setCancelled(true); // All three relics survive the native use animation.
        var player = event.getPlayer();
        var item = player.getInventory().getItem(event.getHand());
        player.clearActiveItem();
        if (!RelicDice.EYE.equals(id) || !BotaniaItems.isAny(item, id) || !RelicDice.isOwnedBy(item, player)) return;
        var pos = item.getPersistentDataContainer().get(destination(player), PersistentDataType.INTEGER_ARRAY);
        if (pos == null || pos.length != 3) return;
        var from = player.getLocation();
        var to = new Location(player.getWorld(), pos[0] + .5, pos[1] + .5, pos[2] + .5, from.getYaw(), from.getPitch());
        int cost = (int) (10 * from.distance(to));
        var funds = BaubleMana.find(player, equipment, cost);
        if (funds.available() < cost || !player.teleport(to.add(0, 1, 0), PlayerTeleportEvent.TeleportCause.PLUGIN)) return;
        funds.spend(cost);
        for (var where : new Location[]{from, player.getLocation()}) {
            where.getWorld().spawnParticle(Particle.PORTAL, where, 16, .3, .5, .3, .15);
            where.getWorld().playSound(where, "botania:flugel_eye_teleport", 1, 1);
        }
        from.getWorld().sendGameEvent(player, GameEvent.TELEPORT, from.toVector());
    }
}
