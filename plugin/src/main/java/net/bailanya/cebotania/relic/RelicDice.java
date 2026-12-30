package net.bailanya.cebotania.relic;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class RelicDice implements Listener {
    public static final String DICE = "botania:dice";
    public static final String ODIN = "botania:odin_ring";
    public static final String THOR = "botania:thor_ring";
    public static final String LOKI = "botania:loki_ring";

    private static final NamespacedKey OWNER = new NamespacedKey("cebotania", "relic_owner");
    public static final String FRUIT = "botania:infinite_fruit";
    public static final String EYE = "botania:flugel_eye";
    public static final String KEY = "botania:king_key";
    private static final Relic[] RELICS = {
            new Relic("infinite_fruit"), new Relic("king_key"), new Relic("flugel_eye"),
            new Relic("thor_ring"), new Relic("odin_ring"), new Relic("loki_ring")
    };

    private final Set<UUID> rolled = new HashSet<>();
    private int rollTick = -1;

    private record Relic(String name, String itemId, NamespacedKey obtainedKey) {
        Relic(String name) {
            this(name, "botania:" + name, new NamespacedKey("cebotania", "obtained_" + name));
        }
    }

    public static ItemStack createBoundDice(Player player) {
        return createBound(DICE, player);
    }

    public static boolean isOwnedBy(ItemStack item, Player player) {
        return item != null && player.getUniqueId().toString().equals(owner(item));
    }

    public static String owner(ItemStack item) {
        return item.getPersistentDataContainer().get(OWNER, PersistentDataType.STRING);
    }

    public static boolean isRing(String id) {
        return ODIN.equals(id) || THOR.equals(id) || LOKI.equals(id);
    }

    public static boolean isReward(String id) {
        return isRing(id) || FRUIT.equals(id) || KEY.equals(id) || EYE.equals(id);
    }

    public static boolean bindIfUnowned(ItemStack item, Player player) {
        if (owner(item) != null || !item.editPersistentDataContainer(data ->
                data.set(OWNER, PersistentDataType.STRING, player.getUniqueId().toString()))) return false;
        String id = BotaniaItems.idOf(item);
        for (Relic relic : RELICS) {
            if (relic.itemId().equals(id)) player.getPersistentDataContainer().set(relic.obtainedKey(), PersistentDataType.BYTE, (byte) 1);
        }
        return true;
    }

    private static ItemStack createBound(String id, Player player) {
        var stack = BotaniaItems.create(id);
        if (stack != null) {
            bindIfUnowned(stack, player);
        }
        return stack;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        var player = event.getPlayer();
        var hand = event.getHand();
        if (hand == null || player.getGameMode() == GameMode.SPECTATOR
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)
                || event.useItemInHand() == Event.Result.DENY || !BotaniaItems.isAny(event.getItem(), DICE)) return;

        var inventory = player.getInventory();
        var dice = inventory.getItem(hand);
        if (dice.getAmount() != 1 || !dice.isSimilar(event.getItem())) return;
        event.setCancelled(true);
        if (owner(dice) != null && !isOwnedBy(dice, player)) {
            player.sendActionBar(Component.text("这枚命运骰子已绑定给其他玩家。", NamedTextColor.RED));
            return;
        }

        int now = Bukkit.getCurrentTick();
        if (rollTick != now) {
            rolled.clear();
            rollTick = now;
        }
        if (rolled.contains(player.getUniqueId())) return;

        var progress = player.getPersistentDataContainer();
        var available = new ArrayList<Relic>(RELICS.length);
        for (var relic : RELICS) {
            if (!progress.has(relic.obtainedKey(), PersistentDataType.BYTE)) available.add(relic);
        }
        if (available.isEmpty()) {
            int face = ThreadLocalRandom.current().nextInt(1, 7);
            var gifts = DiceGifts.roll(face, player.getAttribute(org.bukkit.attribute.Attribute.LUCK).getValue(),
                    ThreadLocalRandom.current());
            inventory.setItem(hand, ItemStack.empty());
            rolled.add(player.getUniqueId());
            for (var gift : gifts) inventory.addItem(gift).values().forEach(extra ->
                    player.getWorld().dropItem(player.getLocation(), extra));
            player.sendActionBar(Component.text("命运骰子掷出了 " + face + " 点", NamedTextColor.DARK_GREEN));
            return;
        }

        var relic = available.get(ThreadLocalRandom.current().nextInt(available.size()));
        var result = createBound(relic.itemId(), player);
        if (result == null) return;

        inventory.setItem(hand, result);
        rolled.add(player.getUniqueId());
        player.sendActionBar(Component.text("获得遗物 ", NamedTextColor.DARK_GREEN)
                .append(Component.translatable("botania.item." + relic.name(), NamedTextColor.GREEN)));
    }
}
