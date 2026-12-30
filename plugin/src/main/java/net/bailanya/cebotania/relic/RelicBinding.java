package net.bailanya.cebotania.relic;

import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;

public final class RelicBinding {
    private RelicBinding() {}

    public static void tick(Player player) {
        if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR) return;
        var inventory = player.getInventory();
        boolean wrongOwner = false;
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            var item = inventory.getItem(slot);
            if (item == null || item.getType() != Material.PAPER) continue;
            String id = BotaniaItems.idOf(item);
            if (!RelicDice.DICE.equals(id) && !RelicDice.isReward(id)) continue;
            if (RelicDice.bindIfUnowned(item, player)) inventory.setItem(slot, item);
            else if (!RelicDice.DICE.equals(id) && !RelicDice.isOwnedBy(item, player)) wrongOwner = true;
        }
        if (wrongOwner && player.getTicksLived() % 10 == 0) {
            player.damage(2, DamageSource.builder(DamageType.MAGIC).build());
        }
    }
}
