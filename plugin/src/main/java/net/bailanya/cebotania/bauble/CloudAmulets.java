package net.bailanya.cebotania.bauble;

import io.papermc.paper.event.packet.ClientTickEndEvent;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Samples the jump key after the vanilla client has sent this tick's input and movement. */
public final class CloudAmulets implements Listener {
    private static final NamespacedKey FALL_BONUS = new NamespacedKey("cebotania", "cloud_jump_fall_buffer");
    private final BaubleEquipment equipment;
    private final Map<UUID, Airborne> airborne = new HashMap<>();

    private static final class Airborne {
        int extraJumps;
        boolean jumpDown = true; // Leaving the ground already counts as the first jump.
    }

    CloudAmulets(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    static int jumpLimit(String id) {
        return switch (id) {
            case BaubleEquipment.CIRRUS_AMULET -> 2;
            case BaubleEquipment.NIMBUS_AMULET -> 3;
            case null, default -> 0;
        };
    }

    private int wornLimit(Player player) {
        return jumpLimit(equipment.equippedId(player, BaubleSlot.NECKLACE.ordinal()));
    }

    @EventHandler
    public void onClientTick(ClientTickEndEvent event) {
        Player player = event.getPlayer();
        if (player.isOnGround() || player.isDead() || player.getGameMode() == GameMode.SPECTATOR) {
            reset(player);
            return;
        }

        var id = player.getUniqueId();
        int limit = wornLimit(player);
        var flight = airborne.get(id);
        if (flight == null) {
            if (limit == 0) return;
            flight = new Airborne();
            airborne.put(id, flight);
        }
        boolean pressed = player.getCurrentInput().isJump();
        boolean rising = pressed && !flight.jumpDown;
        flight.jumpDown = pressed;
        if (!rising || flight.extraJumps + 1 >= limit) return;

        // A sash may have spent its last point since its previous attribute update.
        var belt = equipment.equippedId(player, BaubleSlot.BELT.ordinal());
        if (TravelSash.fromId(belt) != null) BeltAndPendantEffects.refreshBelt(player, belt, equipment);
        var velocity = player.getVelocity();
        velocity.setY(RingNativeEffects.jumpPower(player));
        if (player.isSprinting()) {
            double yaw = Math.toRadians(player.getYaw());
            velocity.setX(velocity.getX() - .2 * Math.sin(yaw));
            velocity.setZ(velocity.getZ() + .2 * Math.cos(yaw));
        }
        player.setVelocity(velocity);
        player.setFallDistance(0);
        BaubleEquipment.applyExhaustion(player, .3f);
        flight.extraJumps++;
        if (flight.extraJumps == 1) equipmentChanged(player);
    }

    void equipmentChanged(Player player) {
        var flight = airborne.get(player.getUniqueId());
        if (flight == null || flight.extraJumps == 0) return;
        var sash = TravelSash.fromId(equipment.equippedId(player, BaubleSlot.BELT.ordinal()));
        int extra = sash == null ? 0 : sash.fallBuffer * Math.max(0, wornLimit(player) - 1);
        BeltAndPendantEffects.modifier(player, Attribute.SAFE_FALL_DISTANCE, FALL_BONUS, extra);
    }

    static void clearBuffer(Player player) {
        BeltAndPendantEffects.modifier(player, Attribute.SAFE_FALL_DISTANCE, FALL_BONUS, 0);
    }

    private void reset(Player player) {
        var flight = airborne.remove(player.getUniqueId());
        if (flight != null && flight.extraJumps > 0) clearBuffer(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        reset(event.getEntity());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        reset(event.getPlayer());
    }
}
