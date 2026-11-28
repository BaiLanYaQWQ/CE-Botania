package net.bailanya.cebotania.bauble;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

public final class TemperanceStone implements Listener {
    private static final String ID = "botania:temperance_stone";
    private static final NamespacedKey ACTIVE = new NamespacedKey("cebotania", "temperance_active");

    public static boolean active(Player player) {
        for (ItemStack stack : player.getInventory()) {
            if (stack != null && stack.getPersistentDataContainer().has(ACTIVE, PersistentDataType.BYTE)
                    && ID.equals(BotaniaItems.idOf(stack))) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void use(PlayerInteractEvent event) {
        var player = event.getPlayer();
        var hand = event.getHand();
        if (player.getGameMode() == GameMode.SPECTATOR || hand == null
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)
                || event.useItemInHand() == Event.Result.DENY || !ID.equals(BotaniaItems.idOf(event.getItem()))) {
            return;
        }
        event.setCancelled(true);
        ItemStack stone = player.getInventory().getItem(hand);
        toggle(player, stone);
        player.getInventory().setItem(hand, stone);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void click(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || player.getGameMode() == GameMode.SPECTATOR
                || event.getClickedInventory() != player.getInventory() || event.getClick() != ClickType.RIGHT
                || !event.getCursor().isEmpty() || !ID.equals(BotaniaItems.idOf(event.getCurrentItem()))) {
            return;
        }
        event.setCancelled(true);
        ItemStack stone = event.getCurrentItem();
        toggle(player, stone);
        event.setCurrentItem(stone);
    }

    private static void toggle(Player player, ItemStack stone) {
        boolean enable = !stone.getPersistentDataContainer().has(ACTIVE, PersistentDataType.BYTE);
        stone.editPersistentDataContainer(data -> {
            if (enable) {
                data.set(ACTIVE, PersistentDataType.BYTE, (byte) 1);
            } else {
                data.remove(ACTIVE);
            }
        });
        player.sendActionBar(Component.translatable("botania.item.temperance_stone").appendSpace()
                .append(Component.translatable(enable ? "options.on" : "options.off")));
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP,
                SoundCategory.NEUTRAL, 0.3f, 0.1f);
    }
}
