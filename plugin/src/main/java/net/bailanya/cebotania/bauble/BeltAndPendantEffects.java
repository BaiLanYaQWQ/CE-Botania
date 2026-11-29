package net.bailanya.cebotania.bauble;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.TypedKey;
import io.papermc.paper.registry.keys.tags.DamageTypeTagKeys;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.Vector;

public final class BeltAndPendantEffects implements Listener, Runnable {
    private static final NamespacedKey TRAVEL = new NamespacedKey("cebotania", "travel_belt");
    private static final NamespacedKey GIRDLE = new NamespacedKey("cebotania", "knockback_belt");
    private final BaubleEquipment equipment;

    public BeltAndPendantEffects(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    private static void modifier(Player player, Attribute attribute, NamespacedKey key, double amount, boolean enable) {
        var instance = player.getAttribute(attribute);
        if (instance == null) return;
        var existing = instance.getModifier(key);
        if (enable && existing == null) {
            instance.addTransientModifier(new AttributeModifier(key, amount, AttributeModifier.Operation.ADD_NUMBER));
        } else if (!enable && existing != null) {
            instance.removeModifier(key);
        }
    }

    static void refreshBelt(Player player, String belt, BaubleEquipment equipment) {
        boolean travel = BaubleEquipment.TRAVEL_BELT.equals(belt);
        applyBelt(player, BaubleEquipment.KNOCKBACK_BELT.equals(belt), travel,
                travel && BaubleMana.request(player, equipment, 1, false));
    }

    private static void applyBelt(Player player, boolean girdle, boolean travel, boolean powered) {
        modifier(player, Attribute.KNOCKBACK_RESISTANCE, GIRDLE, 1, girdle);
        modifier(player, Attribute.EXPLOSION_KNOCKBACK_RESISTANCE, GIRDLE, 1, girdle);
        modifier(player, Attribute.SAFE_FALL_DISTANCE, TRAVEL, 2, travel);
        mobility(player, powered);
    }

    private static void mobility(Player player, boolean powered) {
        modifier(player, Attribute.STEP_HEIGHT, TRAVEL, .65, powered && !player.isSneaking());
        modifier(player, Attribute.JUMP_STRENGTH, TRAVEL, .2, powered);
    }

    public static void clear(Player player) {
        applyBelt(player, false, false, false);
    }

    public void refresh(Player player) {
        refreshBelt(player, equipment.equippedId(player, BaubleSlot.BELT.ordinal()), equipment);
    }

    @Override
    public void run() {
        Bukkit.getOnlinePlayers().forEach(this::tick);
    }

    public void tick(Player player) {
        if (player.isDead()) return;
        if (player.getFireTicks() > 0) {
            String pendant = equipment.equippedId(player, BaubleSlot.NECKLACE.ordinal());
            if (BaubleEquipment.FIRE_PENDANT.equals(pendant) || BaubleEquipment.CRIMSON_PENDANT.equals(pendant)) {
                player.setFireTicks(0);
            }
        }
        if (!BaubleEquipment.TRAVEL_BELT.equals(equipment.equippedId(player, BaubleSlot.BELT.ordinal()))) return;
        var mana = BaubleMana.find(player, equipment, 1);
        boolean powered = mana.available() >= 1;
        mobility(player, powered);
        if (!powered || !(player.isOnGround() || player.isFlying()) || player.isInWaterOrBubbleColumn()) return;
        var input = player.getCurrentInput();
        if (!input.isForward() || input.isBackward()) return;
        // The upstream client adds this horizontal vector in the player's local forward direction.
        double yaw = Math.toRadians(player.getYaw());
        player.setVelocity(player.getVelocity().add(new Vector(-Math.sin(yaw) * .035, 0, Math.cos(yaw) * .035)));
        if (player.getTicksLived() % 10 == 0) mana.spend(1);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)
                || !BaubleEquipment.CRIMSON_PENDANT.equals(equipment.equippedId(player, BaubleSlot.NECKLACE.ordinal()))) return;
        var type = TypedKey.create(RegistryKey.DAMAGE_TYPE, event.getDamageSource().getDamageType().getKey());
        if (Registry.DAMAGE_TYPE.getTag(DamageTypeTagKeys.IS_FIRE).contains(type)) event.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) { refresh(event.getPlayer()); }

    @EventHandler
    public void onRespawn(PlayerPostRespawnEvent event) { refresh(event.getPlayer()); }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) { clear(event.getPlayer()); }
}
