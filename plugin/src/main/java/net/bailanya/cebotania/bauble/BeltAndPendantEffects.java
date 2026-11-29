package net.bailanya.cebotania.bauble;

import net.bailanya.cebotania.brew.BrewItems;
import net.bailanya.cebotania.brew.BrewEffects;
import net.bailanya.cebotania.brew.NativeBrews;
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
    private NativeBrews spawnRules;

    public BeltAndPendantEffects(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    static void modifier(Player player, Attribute attribute, NamespacedKey key, double amount) {
        var instance = player.getAttribute(attribute);
        if (instance == null) return;
        var existing = instance.getModifier(key);
        if (existing != null) {
            if (existing.getAmount() == amount) return;
            instance.removeModifier(key);
        }
        if (amount != 0) {
            instance.addTransientModifier(new AttributeModifier(key, amount, AttributeModifier.Operation.ADD_NUMBER));
        }
    }

    static void refreshBelt(Player player, String belt, BaubleEquipment equipment) {
        var sash = TravelSash.fromId(belt);
        applyBelt(player, BaubleEquipment.KNOCKBACK_BELT.equals(belt), sash,
                sash != null && BaubleMana.request(player, equipment, 1, false));
    }

    private static void applyBelt(Player player, boolean girdle, TravelSash sash, boolean powered) {
        modifier(player, Attribute.KNOCKBACK_RESISTANCE, GIRDLE, girdle ? 1 : 0);
        modifier(player, Attribute.EXPLOSION_KNOCKBACK_RESISTANCE, GIRDLE, girdle ? 1 : 0);
        modifier(player, Attribute.SAFE_FALL_DISTANCE, TRAVEL, sash == null ? 0 : sash.fallBuffer);
        mobility(player, powered ? sash : null);
    }

    private static void mobility(Player player, TravelSash powered) {
        modifier(player, Attribute.STEP_HEIGHT, TRAVEL, powered != null && !player.isSneaking() ? .65 : 0);
        modifier(player, Attribute.JUMP_STRENGTH, TRAVEL, powered == null ? 0 : powered.jump);
    }

    public static void clear(Player player) {
        applyBelt(player, false, null, false);
        CloudAmulets.clearBuffer(player);
    }

    public void refresh(Player player) {
        refreshBelt(player, equipment.equippedId(player, BaubleSlot.BELT.ordinal()), equipment);
    }

    @Override
    public void run() {
        boolean bloodthirst = false;
        for (Player player : Bukkit.getOnlinePlayers()) {
            tick(player);
            bloodthirst |= BrewEffects.bloodthirst(player);
        }
        if (bloodthirst && spawnRules == null) spawnRules = new NativeBrews();
        if (!bloodthirst) close();
    }

    public void close() {
        if (spawnRules != null) {
            spawnRules.close();
            spawnRules = null;
        }
    }

    public void tick(Player player) {
        if (player.isDead()) return;
        BrewEffects.tickCustom(player);
        String pendant = equipment.equippedId(player, BaubleSlot.NECKLACE.ordinal());
        if (BrewItems.PENDANT.equals(pendant)) {
            BrewEffects.wear(player, equipment, equipment.necklaceBrew(player));
        }
        if (BaubleEquipment.SNOWFLAKE_PENDANT.equals(pendant)) equipment.snowflake().tick(player);
        if (player.getFireTicks() > 0) {
            if (BaubleEquipment.FIRE_PENDANT.equals(pendant) || BaubleEquipment.CRIMSON_PENDANT.equals(pendant)) {
                player.setFireTicks(0);
            }
        }
        var sash = TravelSash.fromId(equipment.equippedId(player, BaubleSlot.BELT.ordinal()));
        if (sash == null) return;
        var mana = BaubleMana.find(player, equipment, 1);
        boolean powered = mana.available() >= 1;
        mobility(player, powered ? sash : null);
        if (!powered) return;
        var input = player.getCurrentInput();
        boolean moving = (player.isOnGround() || player.isFlying()) && !player.isInWaterOrBubbleColumn()
                && input.isForward() && !input.isBackward();
        double speed = sash == TravelSash.PLANESTRIDER ? PlanestriderStride.tick(player, moving) : sash.speed;
        if (!moving) return;
        if (speed > 0) {
            double yaw = Math.toRadians(player.getYaw());
            player.setVelocity(player.getVelocity().add(new Vector(-Math.sin(yaw) * speed, 0, Math.cos(yaw) * speed)));
        }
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
