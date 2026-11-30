package net.bailanya.cebotania.bauble;

import net.bailanya.cebotania.block.ManaPoolController;
import net.bailanya.cebotania.listener.TerraShatterer;
import net.bailanya.cebotania.platform.ManaMirror;
import net.bailanya.cebotania.platform.PortableMana;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.LongFunction;

/** A main-thread snapshot of the player's mana sources used for a single transaction. */
public final class BaubleMana {
    private final ArrayList<ManaSource> sources = new ArrayList<>();
    private long available;

    private BaubleMana() {
    }

    public static BaubleMana find(Player player, BaubleEquipment equipment, long needed) {
        var result = new BaubleMana();
        var pools = new HashSet<ManaPoolController>();
        var inventory = player.getInventory();
        for (int slot = 0; slot < 36 && result.available < needed; slot++) {
            int index = slot;
            result.available += collect(result.sources, pools, inventory.getItem(slot),
                    item -> inventory.setItem(index, item));
        }
        if (result.available < needed) {
            result.available += collect(result.sources, pools, inventory.getItemInOffHand(), inventory::setItemInOffHand);
        }
        for (int slot = 0; slot < 2 && result.available < needed; slot++) {
            int index = slot;
            String id = equipment.equippedId(player, slot);
            if ("botania:mana_ring".equals(id) || "botania:mana_ring_greater".equals(id)) {
                result.available += collect(result.sources, pools, equipment.get(player, slot),
                        item -> equipment.set(player, index, item));
            }
        }
        return result;
    }

    public long available() {
        return available;
    }

    public static boolean request(Player player, BaubleEquipment equipment, int cost, boolean consume) {
        var funds = find(player, equipment, cost);
        return consume ? funds.spend(cost) : funds.available >= cost;
    }

    public boolean spend(long amount) {
        if (amount < 0 || amount > available) {
            return false;
        }
        var changes = new ArrayList<Runnable>();
        for (ManaSource source : sources) {
            if (amount == 0) {
                break;
            }
            long taken = Math.min(source.mana(), amount);
            Runnable debit = source.prepareDebit().apply(taken);
            if (debit == null) {
                return false;
            }
            changes.add(debit);
            amount -= taken;
        }
        changes.forEach(Runnable::run);
        sources.clear();
        available = 0;
        return true;
    }

    private static long collect(ArrayList<ManaSource> sources, Set<ManaPoolController> pools,
                                ItemStack item, Consumer<ItemStack> write) {
        if (item == null || item.getAmount() != 1) {
            return 0;
        }
        if (ManaMirror.isMirror(item)) {
            var pool = ManaMirror.pool(item);
            // Different mirrors may refer to the same balance. Count it only once per request.
            if (pool == null || !pools.add(pool)) {
                return 0;
            }
            long balance = pool.mana();
            sources.add(new ManaSource(balance, taken ->
                    pool.mana() >= taken ? () -> pool.extract(taken) : null));
            return balance;
        }
        long mana = TerraShatterer.isShatterer(item) ? 0 : PortableMana.stored(item);
        if (mana > 0) {
            sources.add(new ManaSource(mana, taken -> {
                ItemStack updated = item.clone();
                return PortableMana.setStored(updated, mana - taken) ? () -> write.accept(updated) : null;
            }));
        }
        return mana;
    }

    private record ManaSource(long mana, LongFunction<Runnable> prepareDebit) {
    }
}
