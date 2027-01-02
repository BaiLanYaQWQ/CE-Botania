package net.bailanya.cebotania.flower;

import net.bailanya.cebotania.block.FlowerController;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockPlaceEvent;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** 拆下时只带走颜色进度与自定义序列，不转移储魔。 */
public final class SpectrolusItems implements Listener {
    private static final String ID = "botania:spectrolus";
    private static final NamespacedKey NEXT = new NamespacedKey("cebotania", "next_color");
    private static final NamespacedKey COLORS = new NamespacedKey("cebotania", "color_sequence");
    private record Progress(byte next, byte[] colors) {}
    private final Map<Block, Progress> pending = new HashMap<>();

    private static FlowerController flower(Block block) {
        var world = BukkitAdaptor.adapt(block.getWorld()).storageWorld();
        var entity = world.getBlockEntityAtIfLoaded(new BlockPos(block.getX(), block.getY(), block.getZ()));
        if (entity == null) return null;
        var flower = entity.controller.get(FlowerController.class, 0);
        return flower != null && flower.woolCycle() != null ? flower : null;
    }

    private static Progress capture(Block block) {
        var flower = flower(block);
        if (flower == null) return null;
        var world = block.getWorld();
        var colors = flower.woolCycle().sequence(world);
        var next = flower.nextWool(world);
        byte[] ids = null;
        if (!colors.equals(SpectrolusCycle.defaultSequence(world.getSeed()))) {
            ids = new byte[colors.size()];
            for (int i = 0; i < ids.length; i++) ids[i] = colors.get(i).getWoolData();
        } else if (next == colors.getFirst()) return null;
        return new Progress(next.getWoolData(), ids);
    }

    private static void apply(org.bukkit.inventory.ItemStack stack, Progress progress) {
        stack.editPersistentDataContainer(data -> {
            data.set(NEXT, PersistentDataType.BYTE, progress.next());
            if (progress.colors() != null) data.set(COLORS, PersistentDataType.BYTE_ARRAY, progress.colors());
        });
    }

    public static void preserve(Block block, org.bukkit.inventory.ItemStack stack) {
        var progress = capture(block);
        if (progress != null) apply(stack, progress);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void breaking(BlockBreakEvent event) {
        var block = event.getBlock();
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null || state.isEmpty() || !ID.equals(state.owner().value().id().asString())) return;
        var progress = capture(block);
        if (progress == null) return;
        pending.put(block, progress);
        Bukkit.getScheduler().runTask(org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(getClass()),
                () -> pending.remove(block, progress));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void drop(BlockDropItemEvent event) {
        var progress = pending.remove(event.getBlock());
        if (progress == null) return;
        for (var item : event.getItems()) {
            var stack = item.getItemStack();
            if (!BotaniaItems.isAny(stack, ID)) continue;
            apply(stack, progress);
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
        var id = data.get(NEXT, PersistentDataType.BYTE);
        byte[] ids = data.get(COLORS, PersistentDataType.BYTE_ARRAY);
        if (id == null && ids == null) return;
        var flower = flower(event.bukkitBlock());
        if (flower == null) return;
        var colors = new ArrayList<DyeColor>();
        if (ids != null && ids.length <= 128) for (byte entry : ids) {
            var dye = DyeColor.getByWoolData(entry);
            if (dye == null) return;
            colors.add(dye);
        }
        flower.woolCycle().restore(colors, id == null ? null : DyeColor.getByWoolData(id), event.bukkitBlock().getWorld());
    }
}
