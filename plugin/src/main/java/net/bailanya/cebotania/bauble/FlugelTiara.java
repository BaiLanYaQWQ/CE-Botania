package net.bailanya.cebotania.bauble;

import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import io.papermc.paper.persistence.PersistentDataContainerView;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class FlugelTiara implements Listener {
    static final String ID = "botania:flight_tiara";
    private static final String EYE = "botania:flugel_eye";
    private static final int MAX_FLIGHT = 1200;
    private static final int DASH_COOLDOWN = 80;
    private static final NamespacedKey TIME = new NamespacedKey("cebotania", "tiara_time");
    private static final NamespacedKey DASH = new NamespacedKey("cebotania", "tiara_dash");
    private final BaubleEquipment equipment;
    private final Map<UUID, Motion> players = new HashMap<>();

    public FlugelTiara(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    static void onEquip(PersistentDataContainer slots, ItemStack item) {
        slots.remove(TIME);
        slots.remove(DASH);
        if (item != null) copyState(item.getPersistentDataContainer(), slots);
    }

    static void copyToItem(PersistentDataContainer slots, ItemStack item) {
        item.editPersistentDataContainer(data -> copyState(slots, data));
    }

    private static void copyState(PersistentDataContainerView from, PersistentDataContainer to) {
        Integer time = from.get(TIME, PersistentDataType.INTEGER);
        Integer dash = from.get(DASH, PersistentDataType.INTEGER);
        if (time != null) to.set(TIME, PersistentDataType.INTEGER, time);
        if (dash != null) to.set(DASH, PersistentDataType.INTEGER, dash);
    }

    public void tick(Player player) {
        var uuid = player.getUniqueId();
        if (player.isDead() || !ID.equals(equipment.equippedId(player, BaubleSlot.HEAD.ordinal()))) {
            clear(player);
            return;
        }
        var motion = players.computeIfAbsent(uuid, ignored -> new Motion());
        if (hasNativeFlight(player)) {
            motion.granted = false;
        }
        var data = player.getPersistentDataContainer();
        var slots = data.get(BaubleEquipment.EQUIPMENT, PersistentDataType.TAG_CONTAINER);
        int time = Math.clamp(slots.getOrDefault(TIME, PersistentDataType.INTEGER, MAX_FLIGHT), 0, MAX_FLIGHT);
        int dash = Math.clamp(slots.getOrDefault(DASH, PersistentDataType.INTEGER, 0), 0, DASH_COOLDOWN);
        int nextTime = time;
        int nextDash = dash;
        boolean flying = player.isFlying();
        if (!hasNativeFlight(player) && (motion.granted || !player.getAllowFlight())) {
            int cost = time > 0 ? 35 : 105;
            boolean eligible = time > (flying ? 0 : MAX_FLIGHT / 10) || hasEye(player);
            if (eligible && BaubleMana.request(player, equipment, cost, flying)) {
                if (!player.getAllowFlight()) player.setAllowFlight(true);
                motion.granted = true;
                if (flying && time > 0) nextTime--;
            } else {
                revoke(player, motion);
                flying = false;
            }
        }

        var velocity = player.getVelocity();
        if (flying) {
            motion.gliding = false;
            var forward = horizontal(player);
            if (!motion.sprinting && player.isSprinting() && dash == 0 && !TemperanceStone.active(player)) {
                player.setVelocity(velocity.add(forward));
                player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 1, 1);
                nextDash = DASH_COOLDOWN;
                motion.boostPending = true;
            } else if (dash > 0) {
                if (motion.boostPending) player.setVelocity(velocity.add(forward.multiply(5)));
                motion.boostPending = false;
                nextDash = Math.max(0, dash - 2);
            }
        } else {
            motion.boostPending = false;
            motion.gliding = player.isSneaking() && !player.isOnGround()
                    && (velocity.getY() < -0.7 || motion.gliding);
            if (motion.gliding) {
                player.setVelocity(horizontal(player).multiply(0.6).setY(Math.max(-0.15, velocity.getY())));
                player.setFallDistance(2);
            }
            if (time < MAX_FLIGHT && player.getTicksLived() % (motion.gliding ? 6 : 2) == 0) nextTime++;
        }
        motion.sprinting = player.isSprinting();
        if (nextTime != time || nextDash != dash) {
            // Paying for flight may also update a mana ring in this same container.
            slots = data.get(BaubleEquipment.EQUIPMENT, PersistentDataType.TAG_CONTAINER);
            if (slots == null || !ID.equals(slots.get(BaubleSlot.HEAD.idKey, PersistentDataType.STRING))) return;
            slots.set(TIME, PersistentDataType.INTEGER, nextTime);
            slots.set(DASH, PersistentDataType.INTEGER, nextDash);
            data.set(BaubleEquipment.EQUIPMENT, PersistentDataType.TAG_CONTAINER, slots);
        }
        motion.hud.update(player, nextTime / (float) MAX_FLIGHT,
                flying ? nextDash / (float) DASH_COOLDOWN : 0);
    }

    private static Vector horizontal(Player player) {
        var vector = player.getLocation().getDirection().setY(0);
        return vector.lengthSquared() > 1e-8 ? vector.normalize() : new Vector();
    }

    private static boolean hasEye(Player player) {
        for (var item : player.getInventory()) {
            if (EYE.equals(BotaniaItems.idOf(item))) return true;
        }
        return false;
    }

    private static boolean hasNativeFlight(Player player) {
        return player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR;
    }

    private static void revoke(Player player, Motion motion) {
        if (motion.granted && !hasNativeFlight(player)) {
            if (player.isFlying()) player.setFlying(false);
            player.setAllowFlight(false);
        }
        motion.granted = false;
    }

    public void clear(Player player) {
        var motion = players.remove(player.getUniqueId());
        if (motion != null) {
            motion.hud.hide(player);
            revoke(player, motion);
        }
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        clear(event.getPlayer());
    }

    @EventHandler
    public void die(PlayerDeathEvent event) {
        clear(event.getEntity());
    }

    private static final class Motion {
        private final FlugelHud hud = new FlugelHud();
        private boolean granted;
        private boolean sprinting;
        private boolean gliding;
        private boolean boostPending;
    }
}
