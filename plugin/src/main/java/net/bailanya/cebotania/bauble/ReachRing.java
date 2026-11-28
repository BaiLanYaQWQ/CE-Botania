package net.bailanya.cebotania.bauble;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/** Slot-specific transient modifiers leave the player's base and other plugins' reach intact. */
public final class ReachRing implements Listener {
    private static final NamespacedKey[] KEYS = {
            new NamespacedKey("cebotania", "reach_ring_0"), new NamespacedKey("cebotania", "reach_ring_1")
    };
    private final BaubleEquipment equipment;

    public ReachRing(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    static void apply(Player player, int slot, boolean worn) {
        var reach = player.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        if (reach == null) {
            return;
        }
        var key = KEYS[slot];
        if (worn && reach.getModifier(key) == null) {
            reach.addTransientModifier(new AttributeModifier(key, 3.5, AttributeModifier.Operation.ADD_NUMBER));
        } else if (!worn && reach.getModifier(key) != null) {
            reach.removeModifier(key);
        }
    }

    public static void clear(Player player) {
        for (int slot = 0; slot < KEYS.length; slot++) {
            apply(player, slot, false);
        }
    }

    public void refresh(Player player) {
        for (int slot = 0; slot < KEYS.length; slot++) {
            apply(player, slot, BaubleEquipment.REACH_RING.equals(equipment.equippedId(player, slot)));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerPostRespawnEvent event) {
        refresh(event.getPlayer());
    }
}
