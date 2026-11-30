package net.bailanya.cebotania.bauble;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

public final class TinyPlanet {
    static final String ID = "botania:tiny_planet";
    private static final int RANGE = 8;

    private TinyPlanet() {}

    public static boolean wornBy(Player wearer, BaubleEquipment equipment) {
        return ID.equals(equipment.equippedId(wearer, BaubleSlot.CHARM.ordinal()));
    }

    public static boolean inRange(Location center, Location position) {
        return center.getWorld().equals(position.getWorld())
                && Math.abs(center.getX() - position.getX()) <= RANGE
                && Math.abs(center.getY() - position.getY()) <= RANGE
                && Math.abs(center.getZ() - position.getZ()) <= RANGE;
    }

    public static Vector target(Location center, int orbit) {
        double radius = Math.min(7.5, (Math.max(40, orbit) - 40) / 40.0 + 1.5);
        double angle = Math.toRadians((orbit % 36) * 10);
        return center.toVector().add(new Vector(Math.cos(angle) * radius, 0, Math.sin(angle) * radius));
    }
}
