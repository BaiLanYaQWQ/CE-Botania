package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.ManaMirror;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.Directional;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/** 森林法杖切换池子的传输方向，魔力手镜绑定池子。 */
public final class ManaPoolInteractions implements Listener {

    @EventHandler(ignoreCancelled = true)
    public void onItemMerge(org.bukkit.event.entity.ItemMergeEvent event) {
        // Machine outputs carry an entity flag until picked up. A vanilla merge loses one entity's flags.
        var source = event.getEntity().getScoreboardTags();
        var target = event.getTarget().getScoreboardTags();
        if (source.contains(ManaPoolController.INFUSED) != target.contains(ManaPoolController.INFUSED)
                || source.contains(AlfheimTrade.OUTPUT) != target.contains(AlfheimTrade.OUTPUT)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSneakClick(PlayerInteractEvent event) {
        var player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || hand == null
                || !player.isSneaking() || player.getGameMode() == GameMode.SPECTATOR
                || event.useInteractedBlock() == Event.Result.DENY
                || event.useItemInHand() == Event.Result.DENY) {
            return;
        }
        var held = player.getInventory().getItem(hand);
        if (ManaMirror.bind(held, event.getClickedBlock())) {
            event.setCancelled(true);
            player.getInventory().setItem(hand, held);
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1f);
            return;
        }
        if (hand != EquipmentSlot.HAND || !BotaniaItems.WAND.equals(BotaniaItems.idOf(event.getItem()))) {
            return;
        }
        // 手持物品潜行时，原版在这个事件之后会跳过方块的右键回调。
        ManaPoolController pool = poolAt(event.getClickedBlock());
        if (pool != null) {
            event.setCancelled(true);
            pool.toggleTransferMode();
            ManaPoolBehavior.showStatus(player, pool);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        Block dispenser = event.getBlock();
        if (dispenser.getType() != Material.DISPENSER
                || !BotaniaItems.WAND.equals(BotaniaItems.idOf(event.getItem()))
                || !(dispenser.getBlockData() instanceof Directional facing)) {
            return;
        }
        ManaPoolController pool = poolAt(dispenser.getRelative(facing.getFacing()));
        if (pool != null) {
            event.setCancelled(true);
            pool.toggleTransferMode();
        }
    }

    private static ManaPoolController poolAt(Block target) {
        if (target == null) {
            return null;
        }
        var world = BukkitAdaptor.adapt(target.getWorld()).storageWorld();
        if (world == null) {
            return null;
        }
        var entity = world.getBlockEntityAtIfLoaded(new BlockPos(target.getX(), target.getY(), target.getZ()));
        return entity == null ? null : entity.controller.get(ManaPoolController.class, 0);
    }
}
