package net.bailanya.cebotania.armor;

import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.BaubleMana;
import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Positive counters are powered flight. Negative counters are the fall-protection cooldown. */
public final class SkiesRod implements Listener {
    private static final NamespacedKey COUNTER = new NamespacedKey("botania", "skies_flight");
    private final BaubleEquipment equipment;

    public SkiesRod(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (!event.getAction().isRightClick() || event.useItemInHand() == Event.Result.DENY
                || event.getHand() == null || !BotaniaItems.isAny(event.getItem(), "botania:tornado_rod")) return;
        var player = event.getPlayer();
        var stack = player.getInventory().getItem(event.getHand());
        if (stack.getPersistentDataContainer().has(COUNTER)
                || !BaubleMana.request(player, equipment, BotaniaArmor.toolCost(player, 350), true)) return;
        setCounter(stack, 1);
        player.getInventory().setItem(event.getHand(), stack);
        event.setCancelled(true);
    }

    static void tick(Player player, ItemStack stack, int slot) {
        Integer counter = stack.getPersistentDataContainer().get(COUNTER, PersistentDataType.INTEGER);
        if (counter == null) return;
        player.setFallDistance(0);
        if (counter > 0 && (slot == player.getInventory().getHeldItemSlot() || slot == 40)) {
            double speed = BotaniaArmor.fullSet(player) == BotaniaArmor.MANAWEAVE ? 1.6 : 1.25;
            var velocity = player.getVelocity();
            if (player.isGliding()) {
                var look = player.getEyeLocation().getDirection();
                velocity.multiply(.5).add(look.multiply(.1 + speed * .6));
            } else {
                velocity.setY(speed);
            }
            player.setVelocity(velocity);
            var pos = player.getLocation();
            player.getWorld().spawnParticle(Particle.CLOUD, pos, 5, .1, .02, .1, .01);
            player.getWorld().playSound(pos, "botania:air_rod", 1, 1);
        }
        setCounter(stack, counter == 20 ? -60 : counter + 1);
        player.getInventory().setItem(slot, stack);
    }

    private static void setCounter(ItemStack stack, int value) {
        stack.editPersistentDataContainer(data -> {
            if (value == 0) data.remove(COUNTER);
            else data.set(COUNTER, PersistentDataType.INTEGER, value);
        });
    }
}
