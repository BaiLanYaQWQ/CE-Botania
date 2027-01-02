package net.bailanya.cebotania.block.lens;

import org.bukkit.Location;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.entity.SheepDyeWoolEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/** 实束专用；瞄准探测不调用实体查询或产生伤害。 */
public final class LensEntities {
    private LensEntities() {}

    public static boolean damage(Location from, Location to) {
        var box = BoundingBox.of(from, to).expand(1);
        for (var entity : to.getWorld().getNearbyEntities(box)) {
            if (!(entity instanceof LivingEntity living) || living instanceof Player || living.isDead()
                    || living.getNoDamageTicks() > living.getMaximumNoDamageTicks() / 2) continue;
            living.damage(8, DamageSource.builder(DamageType.MAGIC).withDamageLocation(to).build());
            return true;
        }
        return false;
    }

    public static void influence(Location position, Vector velocity) {
        for (var entity : position.getWorld().getNearbyEntities(position, 3.5, 3.5, 3.5)) {
            if (entity instanceof Item || entity instanceof ExperienceOrb || entity instanceof AbstractArrow
                    || entity instanceof FallingBlock || entity instanceof TNTPrimed) entity.setVelocity(velocity.clone());
        }
    }

    public static boolean collide(LensStack.Part part, Location from, Vector direction, double length, Location source) {
        if (part.kind() == Lens.PAINT && part.dye() != null) {
            var hit = from.getWorld().rayTraceEntities(from, direction, length, .3, Sheep.class::isInstance);
            if (hit != null && hit.getHitEntity() instanceof Sheep sheep) {
                var original = sheep.getColor();
                for (var other : from.getWorld().getNearbyEntitiesByType(Sheep.class, sheep.getLocation(), 20)) {
                    if (other.getColor() != original) continue;
                    var event = new SheepDyeWoolEvent(other, part.dye(), null);
                    if (event.callEvent()) other.setColor(event.getColor());
                }
                return true;
            }
        } else if (part.kind() == Lens.REDIRECT && source != null) {
            var hit = from.getWorld().rayTraceEntities(from, direction, length, .3, Mob.class::isInstance);
            if (hit != null && hit.getHitEntity() instanceof Mob mob) {
                var facing = mob.getEyeLocation();
                facing.setDirection(source.toVector().subtract(facing.toVector()));
                mob.setRotation(facing.getYaw(), facing.getPitch());
            }
        }
        return false;
    }
}
