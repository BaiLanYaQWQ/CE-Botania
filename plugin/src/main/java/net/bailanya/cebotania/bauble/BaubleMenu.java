package net.bailanya.cebotania.bauble;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.Platform;
import net.bailanya.cebotania.relic.RelicDice;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;
import java.util.logging.Level;

/** 饰品菜单。玩家数据保存饰品，菜单里的物品只用于显示。 */
public final class BaubleMenu implements CommandExecutor, Listener {

    private static final int CHESTPLATE_RAW_SLOT = 6;
    private static final int MENU_SIZE = 9;

    private final JavaPlugin plugin;
    private final BaubleEquipment equipment;

    public BaubleMenu(JavaPlugin plugin, BaubleEquipment equipment) {
        this.plugin = plugin;
        this.equipment = equipment;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("只有玩家能打开饰品栏。");
            return true;
        }
        if (args.length != 0) {
            return false;
        }
        open(player);
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        var view = event.getView();
        if (view.getTopInventory().getHolder(false) instanceof Menu menu) {
            clickMenu(player, event, menu);
            return;
        }

        if (view.getType() != InventoryType.CRAFTING
                || event.getRawSlot() != CHESTPLATE_RAW_SLOT
                || event.getSlotType() != InventoryType.SlotType.ARMOR
                || event.getClick() != ClickType.RIGHT
                || !isEmpty(view.getCursor())) {
            return;
        }
        event.setCancelled(true);
        // 打开新容器需等当前背包点击处理完。
        Bukkit.getScheduler().runTask(this.plugin, () -> {
            if (player.isOnline() && player.getOpenInventory() == view && isEmpty(view.getCursor())) {
                open(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Menu
                && event.getRawSlots().stream().anyMatch(slot -> slot < MENU_SIZE)) {
            event.setCancelled(true);
        }
    }

    private void clickMenu(Player player, InventoryClickEvent event, Menu menu) {
        int rawSlot = event.getRawSlot();
        if (!menu.owner.equals(player.getUniqueId())
                || rawSlot < 0
                || event.isShiftClick()
                || event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }
        try {
            if (rawSlot < MENU_SIZE) {
                event.setCancelled(true);
                if (isEmptyCursorClick(event)) {
                    for (var slot : BaubleSlot.ALL) {
                        if (rawSlot == slot.menuIndex) {
                            takeOff(player, slot.ordinal());
                            break;
                        }
                    }
                }
            } else if (isEmptyCursorClick(event) && !isEmpty(event.getCurrentItem())) {
                String id = BotaniaItems.idOf(event.getCurrentItem());
                if (RelicDice.isRing(id)) {
                    event.setCancelled(true);
                    var item = event.getCurrentItem();
                    if (RelicDice.owner(item) != null && !RelicDice.isOwnedBy(item, player)) {
                        player.sendMessage(Platform.mm("<red>这枚遗物戒指已绑定给其他玩家。"));
                        return;
                    }
                    if (equipment.ownedRingSlot(player, id) >= 0) {
                        player.sendMessage(Platform.mm("<red>同种遗物戒指只能佩戴一枚。"));
                        return;
                    }
                }
                for (var slot : BaubleSlot.ALL) {
                    if (!slot.accepts(id)) continue;
                    event.setCancelled(true);
                    if (isEmpty(equipment.get(player, slot.ordinal()))) {
                        putOn(player, slot.ordinal(), event.getSlot(), event.getCurrentItem());
                        return;
                    }
                }
                if (event.isCancelled()) player.sendMessage(Platform.mm("<red>对应的饰品槽已满。"));
            }
        } catch (RuntimeException failure) {
            this.plugin.getLogger().log(Level.WARNING, "无法保存玩家饰品 " + player.getUniqueId(), failure);
            player.sendMessage(Platform.mm("<red>暂时无法保存饰品，请稍后再试。"));
        }
    }

    private static boolean isEmptyCursorClick(InventoryClickEvent event) {
        return (event.getClick() == ClickType.LEFT || event.getClick() == ClickType.RIGHT)
                && isEmpty(event.getView().getCursor());
    }

    private void putOn(Player player, int slot, int inventorySlot, ItemStack item) {
        if (item.getAmount() != 1) {
            player.sendMessage(Platform.mm("<red>请一次只装备一件饰品。"));
            return;
        }
        this.equipment.set(player, slot, item);
        player.getInventory().setItem(inventorySlot, null);
    }

    private void takeOff(Player player, int slot) {
        ItemStack item = this.equipment.get(player, slot);
        if (isEmpty(item)) {
            return;
        }
        int destination = player.getInventory().firstEmpty();
        if (destination == -1) {
            player.sendMessage(Platform.mm("<red>背包已满，饰品仍在原槽。"));
            return;
        }
        this.equipment.set(player, slot, null);
        player.getInventory().setItem(destination, item);
    }

    private void open(Player player) {
        var menu = new Menu(player.getUniqueId());
        for (int slot = 0; slot < MENU_SIZE; slot++) {
            menu.inventory.setItem(slot, pane(Material.GRAY_STAINED_GLASS_PANE, "<gray>饰品"));
        }
        try {
            for (var slot : BaubleSlot.ALL) renderSlot(menu.inventory, slot, equipment.get(player, slot.ordinal()));
        } catch (RuntimeException failure) {
            this.plugin.getLogger().log(Level.WARNING, "无法读取玩家饰品 " + player.getUniqueId(), failure);
            player.sendMessage(Platform.mm("<red>暂时无法读取饰品，请稍后再试。"));
            return;
        }

        player.openInventory(menu.inventory);
    }

    static void refreshSlot(Player player, int slot, ItemStack item) {
        Inventory inventory = player.getOpenInventory().getTopInventory();
        if (inventory.getHolder(false) instanceof Menu menu && menu.owner.equals(player.getUniqueId())) {
            renderSlot(inventory, BaubleSlot.ALL[slot], item);
        }
    }

    private static void renderSlot(Inventory inventory, BaubleSlot slot, ItemStack equipped) {
        // 空槽用占位物品阻挡拖放，所有穿脱经由玩家数据处理。
        if (isEmpty(equipped)) {
            var icon = pane(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "<gray>" + slot.label);
            icon.editMeta(meta -> meta.setItemModel(slot.emptyModel));
            inventory.setItem(slot.menuIndex, icon);
        } else {
            inventory.setItem(slot.menuIndex, equipped.clone());
        }
    }

    private static ItemStack pane(Material material, String name) {
        var item = new ItemStack(material);
        item.editMeta(meta -> meta.displayName(Platform.mm("<!italic>" + name)));
        return item;
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.isEmpty();
    }

    private static final class Menu implements InventoryHolder {
        private final UUID owner;
        private final Inventory inventory;

        private Menu(UUID owner) {
            this.owner = owner;
            this.inventory = Bukkit.createInventory(this, MENU_SIZE, Platform.mm("<dark_green>植物魔法 · 饰品"));
        }

        @Override
        public Inventory getInventory() {
            return this.inventory;
        }
    }
}
