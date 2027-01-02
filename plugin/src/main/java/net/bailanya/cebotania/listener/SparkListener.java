package net.bailanya.cebotania.listener;

import net.bailanya.cebotania.block.SparkUpgrades;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.Platform;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;

/**
 * 火花的交互。
 *
 * <p>火花是一个独立的 item_display 实体，只有**直接点它**才会有反应：
 * 普通点击看信息（含挂着的火花升级件），潜行 + 森林法杖点击拆掉（升级件一并返还）。</p>
 */
public final class SparkListener implements Listener {

    /** 火花实体上记录「宿主池子坐标」的 PDC key 前缀。 */
    public static final String HOST_PREFIX = "cebotania:spark_host:";

    @EventHandler(priority = EventPriority.NORMAL)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!(event.getRightClicked() instanceof ItemDisplay display)) {
            return;
        }
        var pdc = display.getPersistentDataContainer();
        if (!pdc.has(new org.bukkit.NamespacedKey("cebotania", "spark"),
                PersistentDataType.BYTE)) {
            return;
        }
        Player player = event.getPlayer();
        event.setCancelled(true);

        boolean holdingWand = BotaniaItems.holdingWand(player);
        String host = pdc.getOrDefault(
                new org.bukkit.NamespacedKey("cebotania", "spark_host"),
                PersistentDataType.STRING, "?");

        if (holdingWand && player.isSneaking()) {
            // 拆除前把火花上的升级件取出并返还，清理实体 PDC 与坐标备份，避免物品丢失。
            var upgrade = SparkUpgrades.take(display);
            display.remove();
            String extra = "";
            if (upgrade != null) {
                String upgradeId = BotaniaItems.idOf(upgrade);
                player.getInventory().addItem(upgrade).values().forEach(left ->
                        player.getWorld().dropItem(player.getLocation(), left));
                extra = " <light_purple>返还升级件：<white>" + BotaniaItems.displayName(upgradeId);
            }
            Platform.send(player, "<green>已拆除火花 <gray>(" + host + ")" + extra);
            return;
        }
        if (holdingWand) {
            Platform.send(player, "<light_purple>火花 <gray>宿主：<white>" + host);
            String upgradeId = BotaniaItems.idOf(SparkUpgrades.get(display));
            if (!upgradeId.isEmpty()) {
                Platform.send(player, "<light_purple>升级件：<white>" + BotaniaItems.displayName(upgradeId));
            } else {
                Platform.send(player, "<dark_gray>未安装升级件");
            }
            Platform.send(player, "<dark_gray>潜行 + 森林法杖点击可拆除");
            return;
        }
        Platform.send(player, "<light_purple>火花 <gray>（手持森林法杖查看详情）");
    }
}
