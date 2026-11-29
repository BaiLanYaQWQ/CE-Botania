package net.bailanya.cebotania.listener;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class VitreousPickaxe implements Listener {
    public static final String ID = "botania:glass_pickaxe";
    private record Mining(Block block, UUID player) {}
    private final Map<Mining, Collection<ItemStack>> pending = new HashMap<>();
    private final Plugin plugin;

    public VitreousPickaxe(Plugin plugin) { this.plugin = plugin; }

    private static boolean vanillaGlass(Material material) {
        return material.name().endsWith("GLASS") || material.name().endsWith("GLASS_PANE");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        var player = event.getPlayer();
        var block = event.getBlock();
        var tool = player.getInventory().getItemInMainHand();
        if (!event.isDropItems() || player.getGameMode() == GameMode.CREATIVE || !vanillaGlass(block.getType())
                || !BotaniaItems.isAny(tool, ID) || tool.containsEnchantment(Enchantment.SILK_TOUCH)
                || CraftEngineBlocks.isCustomBlock(block) || !Boolean.TRUE.equals(block.getWorld().getGameRuleValue(GameRule.DO_TILE_DROPS))
                || !block.getDrops(tool, player).isEmpty()) return;
        // Roll vanilla loot with a copy. The actual pick never acquires a transferable enchantment.
        var silk = tool.clone();
        silk.addUnsafeEnchantment(Enchantment.SILK_TOUCH, 1);
        var key = new Mining(block, player.getUniqueId());
        var drops = block.getDrops(silk, player);
        pending.put(key, drops);
        plugin.getServer().getScheduler().runTask(plugin, () -> pending.remove(key, drops));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrops(BlockDropItemEvent event) {
        var drops = pending.remove(new Mining(event.getBlock(), event.getPlayer().getUniqueId()));
        if (drops == null || !event.getItems().isEmpty()) return;
        var location = event.getBlock().getLocation();
        for (var stack : drops) location.getWorld().dropItemNaturally(location, stack);
    }
}
