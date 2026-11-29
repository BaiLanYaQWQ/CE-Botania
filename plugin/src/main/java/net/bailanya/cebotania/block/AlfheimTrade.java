package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.recipe.RecipeBook;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 开启的精灵门每 5 tick 检查一次自身的 3×3 通道。 */
public final class AlfheimTrade {

    private final RecipeBook recipes;
    private final Set<UUID> tradedItems = new HashSet<>();
    private int scanTick;

    public AlfheimTrade(RecipeBook recipes) {
        this.recipes = recipes;
    }

    void tick(World world, BlockPos core, boolean alongX, int currentTick) {
        if (this.scanTick != currentTick) {
            this.scanTick = currentTick;
            this.tradedItems.clear();
        }

        var center = new Location(world, core.x() + 0.5, core.y() + 2.5, core.z() + 0.5);
        double widthX = alongX ? 1.5 : 0.5;
        double widthZ = alongX ? 0.5 : 1.5;
        var offers = new ArrayList<Offer>();
        for (Item item : world.getNearbyEntitiesByType(Item.class, center, widthX, 1.5, widthZ)) {
            if (item.isValid() && inside(core, alongX, item.getLocation()) && !item.getScoreboardTags().contains(OUTPUT)
                    && !tradedItems.contains(item.getUniqueId())) {
                var stack = item.getItemStack().clone();
                offers.add(new Offer(item, stack, BotaniaItems.idOf(stack)));
            }
        }
        if (!offers.isEmpty()) {
            for (var recipe : recipes.elvens()) {
                tradeOffers(world, core, alongX, recipe, offers);
            }
        }

        center.setY(core.y() + 2.0);
        double spreadX = alongX ? 1.2 : 0.1;
        double spreadZ = alongX ? 0.1 : 1.2;
        world.spawnParticle(Particle.PORTAL, center, 12, spreadX, 1.2, spreadZ, 0.05);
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
    private record Offer(Item entity, ItemStack stack, String id) {}

    private void tradeOffers(World world, BlockPos core, boolean alongX, RecipeBook.Elven recipe, List<Offer> offers) {
        // Each ingredient scans the gate once. Separate cursors can reserve two units from one stack.
        var cursors = recipe.ingredients().stream().map(slot -> offers.iterator()).toList();
        while (true) {
            var payment = new LinkedHashMap<Offer, Integer>();
            for (int slot = 0; slot < cursors.size(); slot++) {
                var cursor = cursors.get(slot);
                Offer chosen = null;
                while (cursor.hasNext()) {
                    var offer = cursor.next();
                    if (!tradedItems.contains(offer.entity.getUniqueId()) && offer.stack.getAmount() > payment.getOrDefault(offer, 0)
                            && recipe.ingredients().get(slot).matches(offer.id, recipes.tags())) {
                        chosen = offer;
                        break;
                    }
                }
                if (chosen == null) return;
                payment.merge(chosen, 1, Integer::sum);
            }
            trade(world, core, alongX, recipe, payment);
        }
    }

    private void trade(World world, BlockPos core, boolean alongX, RecipeBook.Elven recipe,
                          Map<Offer, Integer> payment) {
        var result = BotaniaItems.create(recipe.output(), recipe.count());
        if (result == null) return;
        var spawnAt = new Location(world, core.x() + 0.5, core.y() + 1.5, core.z() + 0.5);
        var output = world.dropItem(spawnAt, result, item -> {
            item.addScoreboardTag(OUTPUT);
            item.setPickupDelay(10);
        });
        if (!output.isValid()) return;
        // ItemSpawnEvent may cancel or alter the offered items. Commit only after checking them all.
        for (var offer : payment.keySet()) {
            if (!offer.entity.isValid() || !offer.entity.getItemStack().equals(offer.stack)
                    || !inside(core, alongX, offer.entity.getLocation())) {
                output.remove();
                return;
            }
        }
        payment.forEach((offer, cost) -> {
            tradedItems.add(offer.entity.getUniqueId());
            int left = offer.stack.getAmount() - cost;
            if (left == 0) offer.entity.remove();
            else offer.entity.setItemStack(offer.stack.asQuantity(left));
        });
        world.spawnParticle(Particle.PORTAL, spawnAt, 40, 0.6, 0.6, 0.6, 0.3);
    }
}
