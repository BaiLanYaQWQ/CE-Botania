package net.bailanya.cebotania.armor;

import java.util.HashMap;
import java.util.Map;
import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

public enum BotaniaArmor {
    MANASTEEL("manasteel", 0.1F), ELEMENTIUM("elementium", 0.1F),
    TERRASTEEL("terrasteel", 0.2F), MANAWEAVE("manaweave", 0.4F);

    private static final Map<String, BotaniaArmor> ITEMS = new HashMap<>();
    private static final Map<EquipmentSlot, String> PIECES = Map.of(
            EquipmentSlot.HEAD, "helmet", EquipmentSlot.CHEST, "chestplate",
            EquipmentSlot.LEGS, "leggings", EquipmentSlot.FEET, "boots");

    static {
        for (var set : values()) {
            for (var suffix : PIECES.values()) ITEMS.put(set.prefix + suffix, set);
        }
    }

    private final String prefix;
    private final float discount;

    BotaniaArmor(String name, float discount) {
        this.prefix = "botania:" + name + "_";
        this.discount = discount;
    }

    public static BotaniaArmor of(String id) {
        return ITEMS.get(id);
    }

    public boolean wears(Player player, EquipmentSlot slot) {
        return (prefix + PIECES.get(slot)).equals(BotaniaItems.idOf(player.getInventory().getItem(slot)));
    }

    public static BotaniaArmor fullSet(Player player) {
        String head = BotaniaItems.idOf(player.getInventory().getHelmet());
        BotaniaArmor set = of(head);
        if (set == null || !head.equals(set.prefix + "helmet")) return null;
        return set.wears(player, EquipmentSlot.CHEST) && set.wears(player, EquipmentSlot.LEGS)
                && set.wears(player, EquipmentSlot.FEET) ? set : null;
    }

    public static int toolCost(Player player, int cost) {
        var set = fullSet(player);
        return set == null ? cost : (int) (cost * (1F - set.discount));
    }

    public static int manaPerDamage(String id) {
        return id.equals("botania:manaweave_helmet") ? 30 : 70;
    }
}
