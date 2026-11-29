package net.bailanya.cebotania.brew;

import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

final class VialMerging {
    private VialMerging() {}

    static boolean matches(List<ItemStack> grid) {
        String brew = null;
        int count = 0;
        for (var stack : grid) {
            if (stack.isEmpty()) continue;
            if (stack.getAmount() != 1) return false;
            int doses = BrewItems.sips(stack);
            if (doses < 1 || doses > capacity(stack)) return false;
            var infusion = BrewItems.brew(stack);
            if (infusion == null || (brew != null && !brew.equals(infusion.id()))) return false;
            brew = infusion.id();
            count++;
        }
        return count >= 2;
    }

    private static int capacity(ItemStack stack) {
        return BrewItems.capacity(BotaniaItems.idOf(stack));
    }

    static ItemStack result(List<ItemStack> grid) {
        var first = grid.stream().filter(s -> !s.isEmpty()).findFirst().orElseThrow();
        int total = grid.stream().filter(s -> !s.isEmpty()).mapToInt(BrewItems::sips).sum();
        return BrewItems.withSips(first, Math.min(total, capacity(first)));
    }

    static List<ItemStack> remaining(List<ItemStack> grid) {
        var remaining = new ArrayList<ItemStack>(grid.size());
        int room = -1;
        for (var stack : grid) {
            var rest = ItemStack.empty();
            if (!stack.isEmpty()) {
                int doses = BrewItems.sips(stack);
                if (room < 0) room = capacity(stack) - doses;
                else {
                    int transfer = Math.min(room, doses);
                    room -= transfer;
                    if (transfer == doses) rest = BotaniaItems.create(capacity(stack) == 4 ? BrewItems.VIAL : BrewItems.FLASK);
                    else if (transfer == 0) rest = stack.clone();
                    else rest = BrewItems.withSips(stack, doses - transfer);
                }
            }
            remaining.add(rest);
        }
        return remaining;
    }
}
