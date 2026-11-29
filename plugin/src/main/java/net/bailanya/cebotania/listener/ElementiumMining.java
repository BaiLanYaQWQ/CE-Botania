package net.bailanya.cebotania.listener;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.recipe.Tags;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ElementiumMining implements Listener {
    private record Break(Block block, UUID miner) {}
    private final Map<Break, Boolean> breaks = new HashMap<>();
    private final Plugin plugin;
    private boolean cleanupScheduled;
    private final Set<String> disposable;
    private final Set<String> semiDisposable;

    public ElementiumMining(Plugin plugin, Tags tags) {
        this.plugin = plugin;
        disposable = tags.membersOf("botania:disposable");
        semiDisposable = tags.membersOf("botania:semi_disposable");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        var player = event.getPlayer();
        if (!event.isDropItems() || !BotaniaItems.isAny(player.getInventory().getItemInMainHand(), TorchPickaxe.ELEMENTIUM)) return;
        // BlockDropItemEvent runs after the last durability point may already have broken the pick.
        if (!cleanupScheduled) {
            cleanupScheduled = true;
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                breaks.clear();
                cleanupScheduled = false;
            });
        }
        breaks.put(new Break(event.getBlock(), player.getUniqueId()), player.isSneaking());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDrops(BlockDropItemEvent event) {
        Boolean sneaking = breaks.remove(new Break(event.getBlock(), event.getPlayer().getUniqueId()));
        if (sneaking == null || event.getBlockState() instanceof InventoryHolder) return;
        event.getItems().removeIf(drop -> filtered(drop.getItemStack(), sneaking));
    }

    private boolean filtered(ItemStack stack, boolean sneaking) {
        String id = BotaniaItems.idOf(stack);
        // The upstream disposable tag includes the nested vanilla sand item tag.
        return disposable.contains(id) || (id.startsWith("minecraft:") && Tag.ITEMS_SAND.isTagged(stack.getType()))
                || (!sneaking && semiDisposable.contains(id));
    }
}
