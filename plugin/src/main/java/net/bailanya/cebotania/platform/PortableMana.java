package net.bailanya.cebotania.platform;

import net.kyori.adventure.text.Component;
import net.bailanya.cebotania.listener.TerraShatterer;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;

/** 魔力石板和魔力之戒的储量随物品保存。 */
public final class PortableMana {

    static final String TABLET_ID = "botania:mana_tablet";

    // 保留石板的既有键，让便携魔力容器共用同一份存储格式。
    static final NamespacedKey MANA = new NamespacedKey("cebotania", "tablet_mana");

    private PortableMana() {
    }

    public static long capacity(ItemStack stack) {
        return switch (BotaniaItems.idOf(stack)) {
            case TABLET_ID -> ManaTablet.CAPACITY;
            case "botania:mana_ring" -> 500_000L;
            case "botania:mana_ring_greater" -> 2_000_000L;
            case TerraShatterer.ID -> TerraShatterer.CAPACITY;
            default -> 0L;
        };
    }

    public static long stored(ItemStack stack) {
        long capacity = capacity(stack);
        if (capacity == 0) {
            return 0;
        }
        return Math.clamp(stack.getPersistentDataContainer().getOrDefault(MANA, PersistentDataType.LONG, 0L),
                0, capacity);
    }

    public static boolean setStored(ItemStack stack, long amount) {
        long capacity = capacity(stack);
        if (capacity == 0) {
            return false;
        }
        var meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        var data = meta.getPersistentDataContainer();
        long previous = Math.clamp(data.getOrDefault(MANA, PersistentDataType.LONG, 0L), 0, capacity);
        long updated = Math.clamp(amount, 0, capacity);
        data.set(MANA, PersistentDataType.LONG, updated);

        var existingLore = meta.lore();
        var lore = existingLore == null ? new ArrayList<Component>() : new ArrayList<>(existingLore);
        lore.removeIf(manaLine(previous, capacity)::equals);
        lore.add(manaLine(updated, capacity));
        meta.lore(lore);
        applyDisplay(stack, meta, updated, capacity);
        return stack.setItemMeta(meta);
    }

    /** Refresh containers saved before the corresponding client model was installed. */
    public static boolean refreshDisplay(ItemStack stack) {
        if (stack == null || !stack.getPersistentDataContainer().has(MANA)) return false;
        long capacity = capacity(stack);
        if (capacity == 0) return false;
        var meta = stack.getItemMeta();
        return applyDisplay(stack, meta, stored(stack), capacity) && stack.setItemMeta(meta);
    }

    private static boolean applyDisplay(ItemStack stack, ItemMeta meta, long amount, long capacity) {
        if (ManaTablet.isTablet(stack)) return ManaTablet.applyTint(meta, amount);
        if (TerraShatterer.isShatterer(stack)) return false;
        float fraction = amount / (float) capacity;
        float width = Math.round(13 * fraction);
        // Botania uses HSV(fraction / 3, 1, 1), traversing red, yellow and green.
        float sector = fraction / 3F * 6F;
        Color color = Color.fromRGB((int) (255 * Math.min(1F, 2F - sector)),
                (int) (255 * Math.min(1F, sector)), 0);
        var model = meta.getCustomModelDataComponent();
        var floats = new ArrayList<>(model.getFloats());
        var colors = new ArrayList<>(model.getColors());
        if (floats.size() > 1 && floats.get(1) == width && !colors.isEmpty()
                && colors.getFirst().equals(color)) return false;
        if (width == 0 && floats.size() < 2 && colors.isEmpty()) return false;
        // Index zero in the float channel is reserved for CraftEngine's model selector.
        while (floats.size() < 2) floats.add(0F);
        floats.set(1, width);
        if (colors.isEmpty()) colors.add(color);
        else colors.set(0, color);
        model.setFloats(floats);
        model.setColors(colors);
        meta.setCustomModelDataComponent(model);
        return true;
    }

    private static Component manaLine(long amount, long capacity) {
        Component count = Component.text(amount, NamedTextColor.AQUA);
        Component display = capacity == TerraShatterer.CAPACITY
                ? Component.text(TerraShatterer.rankName(amount), NamedTextColor.GREEN).appendSpace().append(count)
                : count.append(Component.text(" / " + capacity, NamedTextColor.DARK_GRAY));
        return display
                .decoration(TextDecoration.ITALIC, false);
    }
}
