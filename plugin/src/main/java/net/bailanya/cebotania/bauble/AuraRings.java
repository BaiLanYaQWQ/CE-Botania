package net.bailanya.cebotania.bauble;

import net.bailanya.cebotania.platform.PortableMana;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Each worn band offers one indivisible packet to the first eligible mana item. */
public final class AuraRings implements Runnable {
    private static final int PACKET = 5;
    private final BaubleEquipment equipment;

    public AuraRings(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    @Override
    public void run() {
        Bukkit.getOnlinePlayers().forEach(this::tick);
    }

    public void tick(Player player) {
        int age = player.getTicksLived();
        if (age % 10 != 0 || player.isDead()) {
            return;
        }
        for (int slot = 0; slot < 2; slot++) {
            String id = equipment.equippedId(player, slot);
            if (BaubleEquipment.GREATER_AURA_RING.equals(id)
                    || (age % 50 == 0 && BaubleEquipment.AURA_RING.equals(id))) {
                chargeFirst(player, PACKET);
            }
        }
    }

    public void chargeFirst(Player player, int packet) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < 36; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (charge(item, packet)) {
                inventory.setItem(slot, item);
                return;
            }
        }
        ItemStack offhand = inventory.getItemInOffHand();
        if (charge(offhand, packet)) {
            inventory.setItemInOffHand(offhand);
            return;
        }
        for (int slot = 0; slot < 2; slot++) {
            ItemStack item = equipment.get(player, slot);
            if (charge(item, packet)) {
                equipment.set(player, slot, item);
                return;
            }
        }
    }

    private static boolean charge(ItemStack item, int packet) {
        if (item == null || item.getAmount() != 1) {
            return false;
        }
        long capacity = PortableMana.capacity(item);
        if (capacity < packet) {
            return false;
        }
        long stored = PortableMana.stored(item);
        return capacity - stored >= packet && PortableMana.setStored(item, stored + packet);
    }
}
