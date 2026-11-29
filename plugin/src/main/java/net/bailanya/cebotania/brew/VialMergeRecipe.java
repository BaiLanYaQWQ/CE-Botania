package net.bailanya.cebotania.brew;

import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftItemStackProxy;
import net.momirealms.craftengine.proxy.minecraft.core.NonNullListProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.crafting.CraftingInputProxy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;

import java.lang.reflect.Proxy;
import java.util.AbstractList;
import java.util.List;

/** Paper's public recipe API cannot specify a per-slot crafting remainder. Use the native special-recipe path. */
public final class VialMergeRecipe implements Listener, org.bukkit.inventory.ComplexRecipe {
    private static final NamespacedKey KEY = new NamespacedKey("botania", "dynamic/merge_vial");
    private final Recipe recipe;

    public VialMergeRecipe() {
        try {
            var crafting = Class.forName("net.minecraft.world.item.crafting.CraftingRecipe");
            var wrapper = Class.forName("org.bukkit.craftbukkit.inventory.CraftComplexRecipe")
                    .getConstructor(NamespacedKey.class, ItemStack.class, crafting);
            // Reuse vanilla's special-recipe book metadata (hidden, no placement hints or displays).
            var defaults = Class.forName("net.minecraft.world.item.crafting.RepairItemRecipe").getField("INSTANCE").get(null);
            var nativeRecipe = Proxy.newProxyInstance(crafting.getClassLoader(), new Class<?>[]{crafting}, (self, method, args) ->
                    switch (method.getName()) {
                        case "matches" -> CraftingInputProxy.INSTANCE.ingredientCount(args[0]) >= 2
                                && VialMerging.matches(grid(args[0]));
                        case "assemble" -> CraftItemStackProxy.INSTANCE.asNMSCopy(VialMerging.result(grid(args[0])));
                        case "getRemainingItems" -> nativeRemainders(args[0]);
                        // CraftEngine filters vanilla complex recipes containing CE items. Expose our own keyed recipe.
                        case "toBukkitRecipe" -> this;
                        case "hashCode" -> System.identityHashCode(self);
                        case "equals" -> self == args[0];
                        case "toString" -> KEY.toString();
                        default -> method.invoke(defaults, args);
                    });
            recipe = (Recipe) wrapper.newInstance(KEY, ItemStack.of(Material.PAPER), nativeRecipe);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot register the Leaves 26.3 vial merging recipe", e);
        }
    }

    private static List<ItemStack> grid(Object input) {
        return new AbstractList<>() {
            @Override public int size() { return CraftingInputProxy.INSTANCE.size(input); }
            @Override public ItemStack get(int slot) {
                return CraftItemStackProxy.INSTANCE.asCraftMirror(CraftingInputProxy.INSTANCE.getItem(input, slot));
            }
        };
    }

    @SuppressWarnings("unchecked")
    private static Object nativeRemainders(Object input) {
        var remaining = VialMerging.remaining(grid(input));
        var result = (List<Object>) NonNullListProxy.INSTANCE.createWithCapacity(remaining.size());
        for (var stack : remaining) result.add(CraftItemStackProxy.INSTANCE.asNMSCopy(stack));
        return result;
    }

    @Override public NamespacedKey getKey() { return KEY; }
    @Override public ItemStack getResult() { return ItemStack.empty(); }

    public void register() {
        if (Bukkit.getRecipe(KEY) == null) Bukkit.addRecipe(recipe, false);
    }
    @EventHandler public void onLoad(ServerLoadEvent event) { register(); }
    @EventHandler public void onReload(ServerResourcesReloadedEvent event) { register(); }
    public void close() {
        if (Bukkit.getRecipe(KEY) == this) Bukkit.removeRecipe(KEY, false);
    }
}
