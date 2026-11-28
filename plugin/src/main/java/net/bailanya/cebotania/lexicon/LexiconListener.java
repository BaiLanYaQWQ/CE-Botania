package net.bailanya.cebotania.lexicon;

import io.papermc.paper.connection.PlayerGameConnection;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;


/** Opens the same illustrated index from either edition of the lexicon. */
public final class LexiconListener implements Listener {
    private final Lexicon lexicon;

    private static boolean isBook(ItemStack stack) {
        return BotaniaItems.isAny(stack, "botania:lexicon", "botania:lexicon_elven");
    }

    public static boolean holdingBook(Player player) {
        var inventory = player.getInventory();
        return isBook(inventory.getItemInMainHand()) || isBook(inventory.getItemInOffHand());
    }

    public LexiconListener(Lexicon lexicon) {
        this.lexicon = lexicon;
    }

    @EventHandler
    public void onBookLink(PlayerCustomClickEvent event) {
        var key = event.getIdentifier();
        String prefix = Lexicon.OPEN.value() + "/";
        if (!key.namespace().equals(Lexicon.OPEN.namespace())
                || !(key.equals(Lexicon.OPEN) || key.value().startsWith(prefix))) return;
        if (event.getCommonConnection() instanceof PlayerGameConnection connection) {
            var player = connection.getPlayer();
            if (holdingBook(player)) {
                var path = key.equals(Lexicon.OPEN) ? new String[0] : key.value().substring(prefix.length()).split("/", 4);
                lexicon.navigate(player, path);
            }
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack held = event.getItem();
        if (!isBook(held)) {
            return;
        }
        event.setCancelled(true);
        this.lexicon.openCategories(player);
    }

}
