package net.bailanya.cebotania.armor;

import io.papermc.paper.datacomponent.DataComponentType;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.momirealms.craftengine.bukkit.item.BukkitItem;
import net.momirealms.craftengine.core.item.recipe.transform.ItemTransformDataProcessors;
import net.momirealms.craftengine.core.util.Key;

import java.util.Set;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

public final class ArmorCrafting {
    private static final Set<DataComponentType> PLAYER_DATA = Set.of(DataComponentTypes.DAMAGE,
            DataComponentTypes.ENCHANTMENTS, DataComponentTypes.REPAIR_COST, DataComponentTypes.CUSTOM_NAME,
            DataComponentTypes.TRIM, DataComponentTypes.LORE, DataComponentTypes.UNBREAKABLE);

    private static final NamespacedKey INK = new NamespacedKey("botania", "phantom_ink");

    private ArmorCrafting() {}

    public static void register() {
        ItemTransformDataProcessors.register(Key.of("botania", "carry_armor"),
                section -> (source, template, result) -> {
                    if (source instanceof BukkitItem in && result instanceof BukkitItem out) {
                        var input = in.getBukkitItem();
                        var output = out.getBukkitItem();
                        output.copyDataFrom(input, PLAYER_DATA::contains);
                        var meta = output.getItemMeta();
                        input.getItemMeta().getPersistentDataContainer().copyTo(meta.getPersistentDataContainer(), false);
                        output.setItemMeta(meta);
                        if (input.getPersistentDataContainer().has(INK)) hideArmor(output);
                    }
                });
        ItemTransformDataProcessors.register(Key.of("botania", "phantom_ink"),
                section -> (source, template, result) -> {
                    if (source instanceof BukkitItem in && result instanceof BukkitItem out) {
                        var input = in.getBukkitItem();
                        var output = out.getBukkitItem();
                        var visible = output.getData(DataComponentTypes.EQUIPPABLE);
                        output.copyDataFrom(input, type -> true);
                        if (input.getPersistentDataContainer().has(INK)) {
                            output.editPersistentDataContainer(pdc -> pdc.remove(INK));
                            output.setData(DataComponentTypes.EQUIPPABLE, visible);
                        } else {
                            output.editPersistentDataContainer(pdc -> pdc.set(INK, PersistentDataType.BOOLEAN, true));
                            hideArmor(output);
                        }
                    }
                });
        ItemTransformDataProcessors.register(Key.of("botania", "ancient_will"), section -> {
            var key = willKey(section.getNonEmptyString("will"));
            return (source, template, result) -> {
                if (source instanceof BukkitItem in && result instanceof BukkitItem out) {
                    var input = in.getBukkitItem();
                    var output = out.getBukkitItem();
                    if (input.getPersistentDataContainer().has(key)) {
                        output.setAmount(0);
                        return;
                    }
                    output.copyDataFrom(input, type -> true);
                    output.editPersistentDataContainer(pdc -> pdc.set(key, PersistentDataType.BOOLEAN, true));
                }
            };
        });
    }

    private static void hideArmor(ItemStack armor) {
        var component = armor.getData(DataComponentTypes.EQUIPPABLE);
        armor.setData(DataComponentTypes.EQUIPPABLE,
                component.toBuilder().assetId(net.kyori.adventure.key.Key.key("botania:invisible")));
    }

    static NamespacedKey willKey(String will) {
        return new NamespacedKey("botania", "ancient_will_" + will);
    }
}
