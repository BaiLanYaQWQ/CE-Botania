package net.bailanya.cebotania.flower;

import net.bailanya.cebotania.block.FlowerController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockPlaceEvent;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;

/** 拆下噬草花时保留最近花朵历史与重复次数，放回后继续计算连击。 */
public final class RafflowsiaItems implements Listener {
    private static final String ID = "botania:rafflowsia";
    private static final NamespacedKey RECENT = new NamespacedKey("cebotania", "rafflowsia_recent");
    private static final NamespacedKey STREAK = new NamespacedKey("cebotania", "rafflowsia_streak");
    private static final NamespacedKey REPEATS = new NamespacedKey("cebotania", "rafflowsia_repeats");
    private record State(String recent, int streak, int repeats) {}
    private final Map<Block, State> pending = new HashMap<>();

    private static FlowerController flower(Block block) {
        var world = BukkitAdaptor.adapt(block.getWorld()).storageWorld();
        var entity = world.getBlockEntityAtIfLoaded(new BlockPos(block.getX(), block.getY(), block.getZ()));
        if (entity == null) return null;
        var flower = entity.controller.get(FlowerController.class, 0);
        return flower != null && flower.rafflowsiaHistory() != null ? flower : null;
    }

    private static State capture(Block block) {
        var flower = flower(block);
        if (flower == null) return null;
        var history = flower.rafflowsiaHistory();
        if (!history.hasHistory()) return null;
        return new State(history.recentCsv(), history.streakLength(), history.repeats());
    }

    private static void apply(org.bukkit.inventory.ItemStack stack, State state) {
        stack.editPersistentDataContainer(data -> {
            data.set(RECENT, PersistentDataType.STRING, state.recent());
            data.set(STREAK, PersistentDataType.INTEGER, state.streak());
            data.set(REPEATS, PersistentDataType.INTEGER, state.repeats());
        });
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void breaking(BlockBreakEvent event) {
        var block = event.getBlock();
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null || state.isEmpty() || !ID.equals(state.owner().value().id().asString())) return;
        var captured = capture(block);
        if (captured == null) return;
        pending.put(block, captured);
        Bukkit.getScheduler().runTask(org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(getClass()),
                () -> pending.remove(block, captured));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void drop(BlockDropItemEvent event) {
        var state = pending.remove(event.getBlock());
        if (state == null) return;
        for (var item : event.getItems()) {
            var stack = item.getItemStack();
            if (!BotaniaItems.isAny(stack, ID)) continue;
            apply(stack, state);
            item.setItemStack(stack);
            break;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void place(CustomBlockPlaceEvent event) {
        if (!ID.equals(event.customBlock().id().toString())) return;
        var inv = event.player().getInventory();
        var stack = event.hand() == InteractionHand.MAIN_HAND ? inv.getItemInMainHand() : inv.getItemInOffHand();
        var data = stack.getPersistentDataContainer();
        if (!data.has(RECENT, PersistentDataType.STRING)) return;
        String recent = data.get(RECENT, PersistentDataType.STRING);
        Integer streak = data.get(STREAK, PersistentDataType.INTEGER);
        Integer repeats = data.get(REPEATS, PersistentDataType.INTEGER);
        var flower = flower(event.bukkitBlock());
        if (flower == null) return;
        flower.rafflowsiaHistory().restore(recent, streak == null ? -1 : streak, repeats == null ? 0 : repeats);
    }
}
