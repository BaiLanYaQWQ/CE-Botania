package net.bailanya.cebotania.bauble;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 地幔指环提供急迫，鱼泳指环在水中提供潮涌能量和海豚的恩惠。 */
public final class MiningWaterRings implements Listener, Runnable {

    private static final int MANTLE_COST = 5;
    private static final int WATER_COST = 3;
    private static final int WATER_FALLBACK = 60;
    private static final RingPotionEffect HASTE = new RingPotionEffect("mantle_haste", PotionEffectType.HASTE, 1);
    private static final RingPotionEffect CONDUIT = new RingPotionEffect("chordata_conduit",
            PotionEffectType.CONDUIT_POWER, 0);
    private static final RingPotionEffect GRACE = new RingPotionEffect("chordata_grace",
            PotionEffectType.DOLPHINS_GRACE, 0);
    private static final RingPotionEffect[] EFFECTS = {HASTE, CONDUIT, GRACE};

    private final BaubleEquipment equipment;
    private final Map<UUID, Map<RingPotionEffect, PotionEffect>> pendingEffects = new HashMap<>();

    public MiningWaterRings(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    @Override
    public void run() {
        Bukkit.getOnlinePlayers().forEach(this::tick);
    }

    public void tick(Player player) {
        applyPendingEffects(player);
        if (player.isDead()) {
            clear(player);
            return;
        }

        boolean mantleWorn = false;
        boolean waterWorn = false;
        for (int slot = 0; slot < 2; slot++) {
            String id = equipment.equippedId(player, slot);
            if (BaubleEquipment.MINING_RING.equals(id)) {
                tickMantle(player);
                mantleWorn = true;
            } else if (!waterWorn && BaubleEquipment.WATER_RING.equals(id)) {
                tickWater(player);
                waterWorn = true;
            }
        }
        if (!mantleWorn) {
            HASTE.clear(player);
        }
        if (!waterWorn) {
            clearWater(player);
        }
    }

    private void tickMantle(Player player) {
        if (!BaubleMana.request(player, equipment, MANTLE_COST, false)) {
            HASTE.clear(player);
            return;
        }
        HASTE.enable(player);
        if (RingNativeEffects.swingAtQuarter(player)) {
            BaubleMana.request(player, equipment, MANTLE_COST, true);
        }
    }

    private void tickWater(Player player) {
        if (!player.isInWaterOrBubbleColumn()) {
            clearWater(player);
        } else if (BaubleMana.request(player, equipment, WATER_COST, true)) {
            enableWater(player);
        } else {
            CONDUIT.fade(player, WATER_FALLBACK);
            GRACE.fade(player, WATER_FALLBACK);
        }
    }

    public static void equipmentChanged(Player player, BaubleEquipment equipment) {
        if (player.isDead()) {
            clear(player);
            return;
        }
        if (equipment.hasEquipped(player, BaubleEquipment.MINING_RING)
                && BaubleMana.request(player, equipment, MANTLE_COST, false)) {
            HASTE.enable(player);
        } else {
            HASTE.clear(player);
        }
        if (!equipment.hasEquipped(player, BaubleEquipment.WATER_RING) || !player.isInWaterOrBubbleColumn()) {
            clearWater(player);
        } else if (BaubleMana.request(player, equipment, WATER_COST, false)) {
            enableWater(player);
        }
    }

    public static void clear(Player player) {
        for (RingPotionEffect effect : EFFECTS) {
            effect.clear(player);
        }
    }

    private static void clearWater(Player player) {
        CONDUIT.clear(player);
        GRACE.clear(player);
    }

    private static void enableWater(Player player) {
        CONDUIT.enable(player);
        if (TemperanceStone.active(player)) {
            GRACE.clear(player);
        } else {
            GRACE.enable(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExternalEffect(EntityPotionEffectEvent event) {
        if (RingPotionEffect.isUpdating() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        for (RingPotionEffect effect : EFFECTS) {
            if (effect.type().equals(event.getModifiedType()) && effect.owns(player, event.getOldEffect())) {
                if (event.getNewEffect() == null) {
                    effect.relinquish(player);
                    var pending = pendingEffects.get(player.getUniqueId());
                    if (pending != null) {
                        pending.remove(effect);
                    }
                } else {
                    pendingEffects.computeIfAbsent(player.getUniqueId(), id -> new HashMap<>())
                            .put(effect, event.getNewEffect());
                }
                break;
            }
        }
    }

    private void applyPendingEffects(Player player) {
        var pending = pendingEffects.remove(player.getUniqueId());
        if (pending != null && !player.isDead()) {
            pending.forEach((effect, incoming) -> effect.yieldTo(player, incoming));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        applyPendingEffects(event.getPlayer());
    }
}
