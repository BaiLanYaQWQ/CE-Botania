package net.bailanya.cebotania.brew;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation;
import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.recipe.Brew;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.key.Key;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

public final class BrewItems {
    public static final String PENDANT = "botania:blood_pendant";
    static final String VIAL = "botania:vial", FLASK = "botania:flask";
    static final String BREW_VIAL = "botania:brew_vial", BREW_FLASK = "botania:brew_flask";
    private static final NamespacedKey BREW = new NamespacedKey("cebotania", "brew");
    static final NamespacedKey SIPS = new NamespacedKey("cebotania", "sips");
    private BrewItems() {}

    public static int multiplier(String container) {
        return switch (container) {
            case VIAL -> 1;
            case FLASK -> 2;
            case PENDANT -> 10;
            default -> 0;
        };
    }

    public static boolean isFilled(ItemStack stack) {
        return stack.getPersistentDataContainer().has(BREW) || BotaniaItems.isAny(stack, BREW_VIAL, BREW_FLASK);
    }

    public static Brew brew(ItemStack stack) {
        String key = stack.getPersistentDataContainer().get(BREW, PersistentDataType.STRING);
        return key == null ? null : BotaniaRuntime.recipes().brews().get(key);
    }

    public static ItemStack fill(String container, Brew brew) {
        if (PENDANT.equals(container) && brew.pendant()) return infused(PENDANT, brew, 0);
        if (VIAL.equals(container)) return infused(BREW_VIAL, brew, 4);
        if (FLASK.equals(container)) return infused(BREW_FLASK, brew, 6);
        throw new IllegalArgumentException("Unsupported brew/container: " + brew.id() + "/" + container);
    }

    static ItemStack infused(String id, Brew brew, int sips) {
        var item = BotaniaItems.create(id);
        var name = Component.translatable(brew.id().replace("botania:", "botania.brew."));
        item.editMeta(meta -> {
            var data = meta.getPersistentDataContainer();
            data.set(BREW, PersistentDataType.STRING, brew.id());
            var model = meta.getCustomModelDataComponent();
            model.setColors(List.of(Color.fromRGB(brew.color())));
            if (sips > 0) {
                data.set(SIPS, PersistentDataType.INTEGER, sips);
                model.setFloats(List.of((float) ((BREW_VIAL.equals(id) ? 4 : 6) - sips)));
                meta.itemName(Component.translatable("botania.item." + id.substring(8), name, Component.text(sips)));
                meta.setMaxStackSize(1);
            }
            var lore = new ArrayList<Component>();
            if (sips == 0) lore.add(name);
            for (var effect : brew.effects()) {
                Component label = Component.translatable("effect." + effect.type().replace(':', '.'));
                if (effect.amplifier() > 0) label = Component.translatable("potion.withAmplifier", label,
                        Component.translatable("potion.potency." + effect.amplifier()));
                if (sips > 0 && effect.duration() > 20) {
                    int seconds = effect.duration() / 20;
                    label = Component.translatable("potion.withDuration", label,
                            Component.text("%d:%02d".formatted(seconds / 60, seconds % 60)));
                }
                if (!lore.contains(label)) lore.add(label);
            }
            meta.lore(lore);
            meta.setCustomModelDataComponent(model);
        });
        if (sips > 0) item.setData(DataComponentTypes.CONSUMABLE, Consumable.consumable()
                .consumeSeconds(BREW_VIAL.equals(id) ? 1.6f : 1.2f).animation(ItemUseAnimation.DRINK)
                .sound(Key.key("minecraft:entity.generic.drink")).hasConsumeParticles(false));
        return item;
    }
}
