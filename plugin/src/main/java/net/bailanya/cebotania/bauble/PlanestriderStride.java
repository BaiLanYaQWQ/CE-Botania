package net.bailanya.cebotania.bauble;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/** While worn, the belt's stride is saved beside its item bytes to avoid re-encoding the item every tick. */
final class PlanestriderStride {
    private static final NamespacedKey STRIDE = new NamespacedKey("cebotania", "planestrider_stride");
    private static final NamespacedKey SPEED = new NamespacedKey("cebotania", "speed");
    private static final NamespacedKey X = new NamespacedKey("cebotania", "old_x");
    private static final NamespacedKey Y = new NamespacedKey("cebotania", "old_y");
    private static final NamespacedKey Z = new NamespacedKey("cebotania", "old_z");

    static void onEquip(PersistentDataContainer slots, ItemStack belt) {
        var state = belt == null ? null : belt.getPersistentDataContainer().get(STRIDE, PersistentDataType.TAG_CONTAINER);
        if (state == null) slots.remove(STRIDE);
        else slots.set(STRIDE, PersistentDataType.TAG_CONTAINER, state);
    }

    static void copyToItem(PersistentDataContainer slots, ItemStack belt) {
        var state = slots.get(STRIDE, PersistentDataType.TAG_CONTAINER);
        if (state != null) belt.editPersistentDataContainer(data -> data.set(STRIDE, PersistentDataType.TAG_CONTAINER, state));
    }

    static float tick(Player player, boolean moving) {
        var data = player.getPersistentDataContainer();
        var slots = data.get(BaubleEquipment.EQUIPMENT, PersistentDataType.TAG_CONTAINER);
        var state = slots.get(STRIDE, PersistentDataType.TAG_CONTAINER);
        if (state == null) state = slots.getAdapterContext().newPersistentDataContainer();
        float speed = state.getOrDefault(SPEED, PersistentDataType.FLOAT, 0f);
        if (!Float.isFinite(speed) || speed < 0 || speed > .25f) speed = 0;
        var pos = player.getLocation();
        double dx = pos.getX() - state.getOrDefault(X, PersistentDataType.DOUBLE, 0d);
        double dy = pos.getY() - state.getOrDefault(Y, PersistentDataType.DOUBLE, 0d);
        double dz = pos.getZ() - state.getOrDefault(Z, PersistentDataType.DOUBLE, 0d);
        float next = speed;
        if (moving) next = Math.min(.25f, speed + .00035f);
        else if (Math.abs(dx) <= .001 && Math.abs(dy) <= .001 && Math.abs(dz) <= .001) next = 0;
        if (next != speed || dx != 0 || dy != 0 || dz != 0) {
            state.set(SPEED, PersistentDataType.FLOAT, next);
            state.set(X, PersistentDataType.DOUBLE, pos.getX());
            state.set(Y, PersistentDataType.DOUBLE, pos.getY());
            state.set(Z, PersistentDataType.DOUBLE, pos.getZ());
            slots.set(STRIDE, PersistentDataType.TAG_CONTAINER, state);
            data.set(BaubleEquipment.EQUIPMENT, PersistentDataType.TAG_CONTAINER, slots);
        }
        return speed;
    }
}
