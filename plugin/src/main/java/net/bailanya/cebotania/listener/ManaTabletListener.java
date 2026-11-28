package net.bailanya.cebotania.listener;

import net.bailanya.cebotania.platform.ManaTablet;
import net.bailanya.cebotania.platform.PortableMana;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.Inventory;

/** Keep dropped tablets alive and refresh the visual data of older saved tablets. */
public final class ManaTabletListener implements Listener {
    @EventHandler(ignoreCancelled = true)
    public void onDespawn(ItemDespawnEvent event) {
        if (ManaTablet.isTablet(event.getEntity().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        refreshInventory(event.getPlayer().getInventory());
    }

    @EventHandler(ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        refreshInventory(event.getInventory());
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawn(ItemSpawnEvent event) {
        refreshDrop(event.getEntity());
    }

    @EventHandler
    public void onLoad(EntitiesLoadEvent event) {
        for (var entity : event.getEntities()) {
            if (entity instanceof Item item) refreshDrop(item);
            if (entity instanceof ItemFrame frame) {
                var stack = frame.getItem();
                if (PortableMana.refreshDisplay(stack)) frame.setItem(stack, false);
            }
        }
    }

    private static void refreshInventory(Inventory inventory) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (PortableMana.refreshDisplay(stack)) inventory.setItem(slot, stack);
        }
    }

    private static void refreshDrop(Item item) {
        var stack = item.getItemStack();
        if (PortableMana.refreshDisplay(stack)) item.setItemStack(stack);
    }
}
