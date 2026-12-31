package net.bailanya.cebotania.block;

import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.Platform;
import net.bailanya.cebotania.recipe.RecipeBook;
import net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent;
import net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.FurnitureDefinition;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorTemplate;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.List;

public final class ApothecaryBehavior extends FurnitureBehaviorTemplate {
    private static final Key KEY = Key.of("botania", "petal_apothecary");

    public static void register() {
        FurnitureBehaviors.register(KEY, (definition, config) -> new ApothecaryBehavior(definition));
        LegacyFurniture.register(KEY);
    }

    private ApothecaryBehavior(FurnitureDefinition definition) { super(definition); }

    @Override public ApothecaryController createController(Furniture furniture) {
        return new ApothecaryController(furniture);
    }

    public static final class Interactions implements Listener {
        @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
        public void interact(FurnitureInteractEvent event) {
            if (!ApothecaryController.ID.equals(event.furniture().id())) return;
            event.setCancelled(true);
            if (event.hand() != InteractionHand.MAIN_HAND || event.player().getGameMode() == GameMode.SPECTATOR) return;
            var table = event.furniture().controller.get(ApothecaryController.class, 0);
            if (table != null) use(event.player(), table);
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void broken(FurnitureBreakEvent event) {
            if (!ApothecaryController.ID.equals(event.furniture().id()) || !event.dropItems()) return;
            var table = event.furniture().controller.get(ApothecaryController.class, 0);
            if (table == null) return;
            for (String id : table.items()) {
                var stack = BotaniaItems.create(id);
                if (stack != null) event.player().getWorld().dropItem(table.center(), stack);
            }
        }
    }

    private static void use(Player player, ApothecaryController table) {
        var inv = player.getInventory();
        ItemStack held = inv.getItemInMainHand();
        if (held.getType() == Material.WATER_BUCKET) {
            if (table.hasWater()) {
                Platform.send(player, "<gray>这台已经有水了");
                return;
            }
            if (!table.water(true)) return;
            if (player.getGameMode() != GameMode.CREATIVE) inv.setItemInMainHand(new ItemStack(Material.BUCKET));
            var center = table.center();
            var world = center.getWorld();
            world.spawnParticle(Particle.SPLASH, center, 18, .2, .1, .2, .02);
            world.playSound(center, Sound.ITEM_BUCKET_EMPTY, 1f, 1.1f);
            Platform.send(player, "<aqua>注入清水");
            return;
        }
        if (held.isEmpty()) {
            if (player.isSneaking()) withdraw(player, table);
            else report(player, table);
            return;
        }
        if (!table.hasWater()) {
            Platform.send(player, "<gray>手持水桶右击注水");
            return;
        }
        String id = BotaniaItems.idOf(held);
        var recipes = BotaniaRuntime.recipes();
        if (!ingredient(recipes, id)) {
            Platform.send(player, "<gray>花药台不能使用这种材料");
            return;
        }
        table.addItem(id);
        var after = held.clone();
        after.setAmount(held.getAmount() - 1);
        inv.setItemInMainHand(after);
        var recipe = recipes.matchApothecary(table.items());
        if (recipe == null) {
            report(player, table);
            return;
        }
        var result = BotaniaItems.create(recipe.output());
        if (result == null || !table.water(false)) {
            Platform.send(player, "<red>未能完成配方，材料留在台内");
            return;
        }
        var spawn = table.center().add(0, .25, 0);
        var world = spawn.getWorld();
        var drop = world.dropItem(spawn, result);
        drop.setVelocity(new Vector(0, .22, 0));
        drop.setPickupDelay(10);
        world.spawnParticle(Particle.HAPPY_VILLAGER, spawn, 12, .25, .1, .25, .01);
        world.playSound(spawn, Sound.BLOCK_GRASS_PLACE, .7f, 1.5f);
        world.playSound(spawn, Sound.ENTITY_ITEM_PICKUP, .4f, 1.8f);
        Platform.send(player, "<green>合成了 " + BotaniaItems.displayNameForMessage(recipe.output()));
    }

    private static boolean ingredient(RecipeBook recipes, String id) {
        return recipes.apothecary().stream().anyMatch(r ->
                r.reagent() != null && r.reagent().matches(id, recipes.tags())
                || r.ingredients().stream().anyMatch(i -> i.matches(id, recipes.tags())));
    }

    private static void withdraw(Player player, ApothecaryController table) {
        var items = table.items();
        if (items.isEmpty()) {
            Platform.send(player, "<gray>台子里没有东西");
            return;
        }
        var stack = BotaniaItems.create(items.getLast());
        if (stack == null) return;
        table.popItem();
        DeviceController.giveBack(player, stack);
        Platform.send(player, "<green>取回 " + BotaniaItems.displayNameForMessage(items.getLast()));
    }

    private static void report(Player player, ApothecaryController table) {
        if (!table.hasWater()) Platform.send(player, "<gray>手持水桶右击注水");
        else if (table.items().isEmpty()) Platform.send(player, "<aqua>台子里有水，尚未投料");
        else Platform.send(player, "<aqua>已投入 <white>" + describeContents(table.items()));
    }

    private static String describeContents(List<String> items) {
        var counts = new LinkedHashMap<String, Integer>();
        for (String id : items) counts.merge(id, 1, Integer::sum);
        var out = new java.util.StringJoiner("、");
        counts.forEach((id, count) -> out.add(BotaniaItems.displayNameForMessage(id) + (count > 1 ? "×" + count : "")));
        return out.toString();
    }
}
