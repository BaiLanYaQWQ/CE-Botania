package net.bailanya.cebotania.boss;

import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Starts normal and hard Gaia fights from a beacon click. */
public final class GaiaRitualListener implements Listener {
    private final GaiaEncounterManager manager;

    public GaiaRitualListener(GaiaEncounterManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBeaconClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        var beacon = event.getClickedBlock();
        if (beacon == null || beacon.getType() != Material.BEACON) return;
        var held = event.getItem();
        boolean hard = BotaniaItems.isAny(held, "botania:gaia_ingot");
        if (!hard && !BotaniaItems.isAny(held, "botania:terrasteel_ingot")) return;
        if (event.getPlayer().getGameMode() == GameMode.SPECTATOR) return;
        event.setCancelled(true);
        manager.start(event.getPlayer(), beacon, hard);
    }
}
