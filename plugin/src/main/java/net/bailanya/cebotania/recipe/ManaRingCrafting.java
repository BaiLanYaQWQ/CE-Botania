package net.bailanya.cebotania.recipe;

import net.bailanya.cebotania.platform.PortableMana;
import net.momirealms.craftengine.bukkit.item.BukkitItem;
import net.momirealms.craftengine.core.item.recipe.transform.ItemTransformDataProcessors;
import net.momirealms.craftengine.core.util.Key;

/** 升级魔力容器时保留原有魔力，成品的其他属性由物品定义决定。 */
public final class ManaRingCrafting {

    private ManaRingCrafting() {
    }

    public static void register() {
        ItemTransformDataProcessors.register(Key.of("botania", "carry_mana"),
                section -> (source, template, result) -> {
                    if (source instanceof BukkitItem input && result instanceof BukkitItem output) {
                        var ingredient = input.getBukkitItem();
                        if (ingredient.getAmount() == 1) {
                            PortableMana.setStored(output.getBukkitItem(), PortableMana.stored(ingredient));
                        }
                    }
                });
    }
}
