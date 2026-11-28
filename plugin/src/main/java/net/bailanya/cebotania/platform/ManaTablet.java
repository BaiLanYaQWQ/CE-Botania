package net.bailanya.cebotania.platform;

import org.bukkit.Color;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;

/** 魔力石板的物品判定与储量。 */
public final class ManaTablet {

    public static final long CAPACITY = 500_000L;

    private ManaTablet() {
    }

    public static boolean isTablet(ItemStack stack) {
        return PortableMana.TABLET_ID.equals(BotaniaItems.idOf(stack));
    }

    public static long stored(ItemStack stack) {
        return isTablet(stack) ? PortableMana.stored(stack) : 0;
    }

    public static boolean setStored(ItemStack stack, long amount) {
        return isTablet(stack) && PortableMana.setStored(stack, amount);
    }

    /** Recover the visual component of tablets saved before the mana overlay was supported. */
    public static boolean refreshTint(ItemStack stack) {
        if (stack == null || !stack.getPersistentDataContainer().has(PortableMana.MANA) || !isTablet(stack)) return false;
        var meta = stack.getItemMeta();
        return applyTint(meta, stored(stack)) && stack.setItemMeta(meta);
    }

    static boolean applyTint(ItemMeta meta, long amount) {
        // Botania's ColorHandler uses HSV(0.528, mana / capacity, 1) with truncated RGB channels.
        float saturation = (float) amount / CAPACITY;
        int red = (int) ((1F - saturation) * 255);
        int green = (int) ((1F - saturation * (0.528F * 6 - 3)) * 255);
        Color color = Color.fromRGB(red, green, 255);
        var model = meta.getCustomModelDataComponent();
        var colors = new ArrayList<>(model.getColors());
        if (colors.isEmpty()) {
            if (amount == 0) return false; // The resource pack defaults to white.
            colors.add(color);
        } else {
            if (colors.getFirst().equals(color)) return false;
            colors.set(0, color);
        }
        model.setColors(colors);
        meta.setCustomModelDataComponent(model);
        return true;
    }
}
