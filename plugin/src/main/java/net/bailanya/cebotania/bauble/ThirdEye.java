package net.bailanya.cebotania.bauble;

import org.bukkit.GameMode;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;

public final class ThirdEye {
    static final String ID = "botania:third_eye";
    private static final int RANGE = 24;
    private static final int COST = 2;

    private ThirdEye() {}

    public static void tick(Player wearer, BaubleEquipment equipment) {
        if (!ID.equals(equipment.equippedId(wearer, BaubleSlot.BODY.ordinal()))) return;
        var bounds = BoundingBox.of(wearer.getLocation(), RANGE, RANGE, RANGE);
        for (var entity : wearer.getWorld().getNearbyEntities(bounds, entity ->
                entity instanceof LivingEntity living && canReveal(wearer, living))) {
            var living = (LivingEntity) entity;
            var existing = living.getPotionEffect(PotionEffectType.GLOWING);
            if (existing != null && (existing.isInfinite() || existing.getDuration() > 2)) continue;
            if (!BaubleMana.request(wearer, equipment, COST, true)) break;
            living.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 12, 0));
        }
    }

    private static boolean canReveal(Player wearer, LivingEntity target) {
        if (target.isDead()) return false;
        if (target instanceof Mob mob && mob.getTarget() instanceof Player attacked) {
            if (attacked.equals(wearer) || !wearer.getWorld().getPVP()
                    || attacked.getGameMode() == GameMode.CREATIVE || attacked.getGameMode() == GameMode.SPECTATOR) return true;
            var allied = wearer.getScoreboard().getEntryTeam(wearer.getName());
            if (allied != null && !allied.allowFriendlyFire() && allied.hasEntry(attacked.getName())) return true;
        }
        return target instanceof Enemy && (!(target instanceof Tameable tameable) || !tameable.isTamed());
    }
}
