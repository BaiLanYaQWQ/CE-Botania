package net.bailanya.cebotania.armor;

import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.Set;
import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.inventory.ItemStack;

/** Upgrade pre-component Botania armor on first inventory tick, preserving player-owned data. */
final class ArmorUpgrade {
    private ArmorUpgrade() {}

    static ItemStack refresh(ItemStack stack) {
        var attrs = stack.getData(DataComponentTypes.ATTRIBUTE_MODIFIERS);
        if (attrs != null && attrs.modifiers().stream()
                .anyMatch(e -> e.modifier().getKey().getNamespace().equals("botania"))) return stack;
        String id = BotaniaItems.idOf(stack);
        if (BotaniaArmor.of(id) == null) return stack;
        var canonical = BotaniaItems.create(id);
        var updated = stack.withType(canonical.getType());
        var fields = Set.of(DataComponentTypes.ATTRIBUTE_MODIFIERS, DataComponentTypes.ENCHANTABLE,
                DataComponentTypes.MAX_DAMAGE, DataComponentTypes.EQUIPPABLE);
        updated.copyDataFrom(canonical, fields::contains);
        int damage = stack.getDataOrDefault(DataComponentTypes.DAMAGE, 0);
        int max = canonical.getData(DataComponentTypes.MAX_DAMAGE);
        if (damage >= max) updated.setData(DataComponentTypes.DAMAGE, max - 1);
        return updated;
    }
}
