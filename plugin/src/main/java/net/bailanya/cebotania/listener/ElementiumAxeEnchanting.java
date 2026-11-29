package net.bailanya.cebotania.listener;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.TypedKey;
import io.papermc.paper.registry.keys.tags.EnchantmentTagKeys;
import io.papermc.paper.registry.set.RegistrySet;
import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;

import java.util.Map;
import java.util.Random;

/** Use the server's weighted selection with Looting added only for the Elementium axe. */
public final class ElementiumAxeEnchanting implements Listener {
    private static Map<Enchantment, Integer> roll(ItemStack axe, int cost, Random random) {
        var type = TypedKey.create(RegistryKey.ITEM, axe.getType().getKey());
        var candidates = Registry.ENCHANTMENT.getTagValues(EnchantmentTagKeys.IN_ENCHANTING_TABLE)
                .stream().filter(e -> {
                    var primary = e.getPrimaryItems();
                    return e == Enchantment.LOOTING || (primary == null ? e.getSupportedItems() : primary).contains(type);
                }).toList();
        // Books accept every candidate, so the native roller can select Looting with its usual weight.
        var book = ItemStack.of(Material.BOOK);
        book.copyDataFrom(axe, t -> t == DataComponentTypes.ENCHANTABLE);
        var enchanted = book.enchantWithLevels(cost, RegistrySet.keySetFromValues(RegistryKey.ENCHANTMENT, candidates), random);
        return enchanted.getItemMeta() instanceof EnchantmentStorageMeta meta ? meta.getStoredEnchants() : Map.of();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPrepare(PrepareItemEnchantEvent event) {
        if (!BotaniaItems.isAny(event.getItem(), ElementiumTools.AXE)) return;
        var offers = event.getOffers();
        for (int i = 0; i < offers.length; i++) {
            var offer = offers[i];
            if (offer == null) continue;
            var random = new Random(event.getEnchanter().getEnchantmentSeed() + i);
            var options = roll(event.getItem(), offer.getCost(), random);
            if (options.isEmpty()) {
                offers[i] = null;
                continue;
            }
            var hint = options.entrySet().stream().skip(random.nextInt(options.size())).findFirst().orElseThrow();
            offer.setEnchantment(hint.getKey());
            offer.setEnchantmentLevel(hint.getValue());
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent event) {
        if (!BotaniaItems.isAny(event.getItem(), ElementiumTools.AXE)) return;
        var random = new Random(event.getEnchanter().getEnchantmentSeed() + event.whichButton());
        var selected = roll(event.getItem(), event.getExpLevelCost(), random);
        event.getEnchantsToAdd().clear();
        event.getEnchantsToAdd().putAll(selected);
    }
}
