package net.bailanya.cebotania.armor;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class AncientWills implements Listener {
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCritical(EntityDamageByEntityEvent event) {
        if (!event.isCritical() || !(event.getDamager() instanceof Player player)
                || !(event.getEntity() instanceof LivingEntity target)
                || BotaniaArmor.fullSet(player) != BotaniaArmor.TERRASTEEL) return;
        var data = player.getInventory().getHelmet().getPersistentDataContainer();
        if (data.has(ArmorCrafting.willKey("dharok"))) {
            event.setDamage(event.getDamage() * (1 + (1 - player.getHealth() / player.getMaxHealth()) * .5));
        }
        if (data.has(ArmorCrafting.willKey("verac")) && event.isApplicable(DamageModifier.ARMOR)) {
            event.setDamage(DamageModifier.ARMOR, 0);
        }
        if (data.has(ArmorCrafting.willKey("guthan"))) player.heal(event.getDamage() * .25);
        if (data.has(ArmorCrafting.willKey("ahrim"))) target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 20, 1));
        if (data.has(ArmorCrafting.willKey("torag"))) target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
        if (data.has(ArmorCrafting.willKey("karil"))) target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 60, 1));
    }
}
