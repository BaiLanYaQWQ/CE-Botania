package net.bailanya.cebotania.relic;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import io.papermc.paper.registry.RegistryKey;
import net.bailanya.cebotania.bauble.BaubleEquipment;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.Set;

public final class OdinRing implements Listener {
    private static final NamespacedKey HEALTH = new NamespacedKey("cebotania", "odin_health");
    private static final Set<DamageType> IMMUNE = Set.of(DamageType.DROWN, DamageType.FALL,
            DamageType.IN_WALL, DamageType.STARVE, DamageType.FLY_INTO_WALL);
    private final BaubleEquipment equipment;

    public OdinRing(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    private static boolean worn(Player player, BaubleEquipment equipment) {
        return !player.isDead() && player.getGameMode() != GameMode.SPECTATOR
                && equipment.ownedRingSlot(player, RelicDice.ODIN) >= 0;
    }

    public static void refresh(Player player, BaubleEquipment equipment) {
        apply(player, worn(player, equipment));
    }

    public static void clear(Player player) {
        apply(player, false);
    }

    private static void apply(Player player, boolean worn) {
        var health = player.getAttribute(Attribute.MAX_HEALTH);
        if (health == null) return;
        if (worn && health.getModifier(HEALTH) == null) {
            health.addTransientModifier(new AttributeModifier(HEALTH, 20, AttributeModifier.Operation.ADD_NUMBER));
        } else if (!worn && health.getModifier(HEALTH) != null) {
            health.removeModifier(HEALTH);
            if (!player.isDead() && player.getHealth() > health.getValue()) player.setHealth(health.getValue());
        }
    }

    public void tick(Player player) {
        if (player.getFireTicks() > 0 && worn(player, equipment)) player.setFireTicks(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void damage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !worn(player, equipment)) return;
        var type = event.getDamageSource().getDamageType();
        if (IMMUNE.contains(type)
                || Registry.DAMAGE_TYPE.getTagValues(RegistryKey.DAMAGE_TYPE.tagKey("minecraft:is_fire")).contains(type)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void join(PlayerJoinEvent event) {
        refresh(event.getPlayer(), equipment);
    }

    @EventHandler
    public void respawn(PlayerPostRespawnEvent event) {
        refresh(event.getPlayer(), equipment);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void changeMode(PlayerGameModeChangeEvent event) {
        var player = event.getPlayer();
        apply(player, !player.isDead() && event.getNewGameMode() != GameMode.SPECTATOR
                && equipment.ownedRingSlot(player, RelicDice.ODIN) >= 0);
    }
}
