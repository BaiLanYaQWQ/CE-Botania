package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.recipe.RecipeBook;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Item;

import java.util.LinkedHashMap;
import java.util.Map;

/** 开启的精灵门每 5 tick 检查一次自身的 3×3 通道。 */
public final class AlfheimTrade {

    private static final Particle.DustOptions ELVEN_GREEN = new Particle.DustOptions(Color.fromRGB(77, 229, 82), 0.75f);

    private final RecipeBook recipes;

    public AlfheimTrade(RecipeBook recipes) {
        this.recipes = recipes;
    }

    void tick(World world, BlockPos core, boolean alongX, Map<String, Long> inventory, Runnable changed) {
        var center = new Location(world, core.x() + 0.5, core.y() + 2.5, core.z() + 0.5);
        double widthX = alongX ? 1.5 : 0.5;
        double widthZ = alongX ? 0.5 : 1.5;
        for (Item item : world.getNearbyEntitiesByType(Item.class, center, widthX, 1.5, widthZ)) {
            if (!item.isValid() || !inside(core, alongX, item.getLocation()) || item.getScoreboardTags().contains(OUTPUT)) continue;
            var stack = item.getItemStack();
            var id = BotaniaItems.idOf(stack);
            boolean accepted = recipes.elvens().stream().anyMatch(recipe -> recipe.ingredients().stream()
                    .anyMatch(slot -> slot.matches(id, recipes.tags())));
            if (!accepted) continue;
            inventory.merge(id, (long) stack.getAmount(), Long::sum);
            item.remove();
            changed.run();
        }
        if (!inventory.isEmpty()) {
            for (var recipe : recipes.elvens()) {
                var payment = new LinkedHashMap<String, Long>();
                for (var slot : recipe.ingredients()) {
                    var match = inventory.entrySet().stream().filter(e -> e.getValue() > payment.getOrDefault(e.getKey(), 0L)
                            && slot.matches(e.getKey(), recipes.tags())).findFirst();
                    if (match.isEmpty()) break;
                    payment.merge(match.get().getKey(), 1L, Long::sum);
                }
                if (payment.values().stream().mapToLong(Long::longValue).sum() != recipe.ingredients().size()) continue;
                var result = BotaniaItems.create(recipe.output(), recipe.count());
                if (result == null) continue;
                var spawnAt = center.clone().subtract(0, 1, 0);
                var output = world.dropItem(spawnAt, result, item -> {
                    item.addScoreboardTag(OUTPUT);
                    item.setPickupDelay(10);
                });
                if (!output.isValid()) continue;
                payment.forEach((id, count) -> inventory.compute(id, (k, n) -> n.equals(count) ? null : n - count));
                changed.run();
                world.spawnParticle(Particle.DUST, spawnAt, 40, 0.6, 0.6, 0.6, 0, ELVEN_GREEN);
            }
        }

        center.setY(core.y() + 2.0);
        double spreadX = alongX ? 1.2 : 0.1;
        double spreadZ = alongX ? 0.1 : 1.2;
        world.spawnParticle(Particle.DUST, center, 12, spreadX, 1.2, spreadZ, 0, ELVEN_GREEN);
        world.spawnParticle(Particle.WARPED_SPORE, center, 6, spreadX, 1.2, spreadZ, 0.01);
    }

    private static boolean inside(BlockPos core, boolean alongX, Location location) {
        int dx = location.getBlockX() - core.x();
        int dy = location.getBlockY() - core.y();
        int dz = location.getBlockZ() - core.z();
        return dy >= 1 && dy <= 3
                && (alongX ? Math.abs(dx) <= 1 && dz == 0 : dx == 0 && Math.abs(dz) <= 1);
    }

    static final String OUTPUT = "cebotania.elven_output";
}
