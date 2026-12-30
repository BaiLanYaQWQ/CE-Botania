package net.bailanya.cebotania.relic;

import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/** The six Botania dice/roll_N gift tables, including their nested Gaia pools. */
public final class DiceGifts {
    private DiceGifts() {}
    private record Table(int essenceMin, int essenceMax, int materialMin, int materialMax, int rollsMin, int rollsMax) {}
    private static final List<Table> TABLES = List.of(
            new Table(2,16,0,0,0,0), new Table(2,4,0,0,0,0), new Table(4,6,0,0,2,4),
            new Table(4,8,2,10,0,0), new Table(6,10,4,8,0,3), new Table(8,12,5,10,1,3));
    private static final String[] RUNES = {"water","fire","earth","air","spring","summer","autumn","winter",
            "mana","lust","gluttony","greed","sloth","wrath","envy","pride"};

    public static List<ItemStack> roll(int face, double luck, RandomGenerator random) {
        Table table = TABLES.get(face - 1);
        var gifts = new ArrayList<ItemStack>();
        gifts.add(stack("life_essence", random.nextInt(table.essenceMin, table.essenceMax + 1)));
        if (face == 2) gifts.add(stack("overgrowth_seed", 1));
        if (table.materialMax > 0) {
            for (var material : List.of("manasteel_ingot", "mana_pearl", "mana_diamond")) {
                double chance = switch (material) {
                    case "manasteel_ingot" -> .9;
                    case "mana_pearl" -> .7;
                    default -> .5;
                };
                if (random.nextDouble() < chance)
                    gifts.add(stack(material, random.nextInt(table.materialMin, table.materialMax + 1)));
            }
        }
        int runeRolls = random.nextInt(table.rollsMin, table.rollsMax + 1);
        for (int i = 0; i < runeRolls; i++) {
            gifts.add(stack("rune_" + RUNES[random.nextInt(RUNES.length)], random.nextInt(1, 4)));
        }
        if (face == 6) {
            int darkWeight = Math.max(0, (int) Math.floor(3 + luck));
            boolean dark = random.nextDouble(7.0 + darkWeight) < darkWeight;
            gifts.add(stack(dark ? "blacker_lotus" : "black_lotus", dark ? 1 : random.nextInt(1, 4)));
        }
        return gifts;
    }

    private static ItemStack stack(String name, int count) {
        return java.util.Objects.requireNonNull(BotaniaItems.create("botania:" + name, count), name);
    }
}
