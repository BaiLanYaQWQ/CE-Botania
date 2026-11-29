package net.bailanya.cebotania.flower;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemContainerContents;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Container;
import org.bukkit.block.Chest;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerAttemptPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class FlowerPouch implements Listener {
    private static final String ID = "botania:flower_bag";
    private static final Map<String, Integer> FLOWER_SLOTS = new HashMap<>();
    private static final int SIZE = 32;
    static {
        for (var color : DyeColor.values()) {
            String prefix = "botania:" + color.name().toLowerCase(Locale.ROOT);
            FLOWER_SLOTS.put(prefix + "_mystical_flower", (int) color.getWoolData());
            FLOWER_SLOTS.put(prefix + "_double_flower", 16 + color.getWoolData());
        }
    }

    private static List<ItemStack> contents(ItemStack bag) {
        var data = bag.getData(DataComponentTypes.CONTAINER);
        return data == null ? List.of() : data.contents();
    }

    private static ItemStack get(List<ItemStack> contents, int slot) {
        return slot < contents.size() ? contents.get(slot) : ItemStack.empty();
    }

    private static void write(ItemStack bag, int slot, ItemStack stack) {
        var contents = new ArrayList<>(contents(bag));
        while (contents.size() <= slot) contents.add(ItemStack.empty());
        contents.set(slot, stack);
        while (!contents.isEmpty() && contents.getLast().isEmpty()) contents.removeLast();
        if (contents.isEmpty()) bag.resetData(DataComponentTypes.CONTAINER);
        else bag.setData(DataComponentTypes.CONTAINER, ItemContainerContents.containerContents(contents));
    }

    private static int insert(ItemStack bag, int slot, ItemStack flowers, int requested) {
        var existing = get(contents(bag), slot);
        if (!existing.isEmpty() && !existing.isSimilar(flowers)) return 0;
        int moved = Math.min(requested, Math.min(64, flowers.getMaxStackSize()) - existing.getAmount());
        if (moved <= 0) return 0;
        write(bag, slot, flowers.asQuantity(existing.getAmount() + moved));
        return moved;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void pickup(PlayerAttemptPickupItemEvent event) {
        var player = event.getPlayer();
        var entity = event.getItem();
        if (!player.getCanPickupItems() || !entity.canPlayerPickup() || player.getGameMode() == GameMode.SPECTATOR
                || entity.getOwner() != null && !entity.getOwner().equals(player.getUniqueId())) return;
        var flowers = entity.getItemStack();
        Integer slot = FLOWER_SLOTS.get(BotaniaItems.idOf(flowers));
        if (slot == null) return;
        var inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (i == inv.getHeldItemSlot()) continue;
            var bag = inv.getItem(i);
            if (!BotaniaItems.isAny(bag, ID) || bag.getAmount() != 1) continue;
            int moved = insert(bag, slot, flowers, flowers.getAmount());
            if (moved == 0) continue;
            inv.setItem(i, bag);
            if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu menu && menu.bagSlot == i) {
                menu.refresh(bag);
            }
            event.setCancelled(true);
            event.setFlyAtPlayer(false);
            player.playPickupItemAnimation(entity, moved);
            if (moved == flowers.getAmount()) entity.remove();
            else entity.setItemStack(flowers.asQuantity(flowers.getAmount() - moved));
            return;
        }
    }

    @EventHandler
    public void destroyed(EntityRemoveEvent event) {
        if (event.getCause() == EntityRemoveEvent.Cause.DEATH && event.getEntity() instanceof Item item
                && BotaniaItems.isAny(item.getItemStack(), ID)) {
            for (var flowers : contents(item.getItemStack())) {
                if (!flowers.isEmpty()) item.getWorld().dropItem(item.getLocation(), flowers);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void open(PlayerInteractEvent event) {
        if (!event.getAction().isRightClick() || event.useItemInHand() == Event.Result.DENY
                || !BotaniaItems.isAny(event.getItem(), ID) || event.getItem().getAmount() != 1) return;
        var player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        if (event.getClickedBlock() != null && (event.useInteractedBlock() == Event.Result.DENY
                || event.getClickedBlock().getType().isInteractable() && !player.isSneaking())) return;
        event.setCancelled(true);
        var slot = event.getHand() == EquipmentSlot.OFF_HAND ? 40 : player.getInventory().getHeldItemSlot();
        if (player.isSneaking() && event.getClickedBlock() != null
                && event.getClickedBlock().getState() instanceof Container container) {
            var destination = container.getInventory();
            // Only unrestricted storage slots accept arbitrary flowers.
            switch (destination.getType()) {
                case CHEST, BARREL, SHULKER_BOX, HOPPER, DISPENSER, DROPPER -> {
                    if (blocked(container)) return;
                    if (destination instanceof DoubleChestInventory chest
                            && (blocked(chest.getLeftSide().getHolder()) || blocked(chest.getRightSide().getHolder()))) return;
                    var bag = player.getInventory().getItem(slot);
                    var stacks = contents(bag);
                    for (int i = 0; i < stacks.size(); i++) {
                        var flowers = stacks.get(i);
                        if (flowers.isEmpty()) continue;
                        var left = destination.addItem(flowers.clone());
                        write(bag, i, left.getOrDefault(0, ItemStack.empty()));
                    }
                    player.getInventory().setItem(slot, bag);
                    return;
                }
                default -> { }
            }
        }
        var menu = new Menu(slot, event.getItem());
        player.openInventory(menu.inventory);
    }

    private static boolean blocked(InventoryHolder holder) {
        return holder instanceof Container container && container.isLocked()
                || holder instanceof Chest chest && chest.isBlocked();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void click(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || player.getGameMode() == GameMode.SPECTATOR) return;
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Menu menu)) {
            if (event.getClick() == ClickType.RIGHT && event.getClickedInventory() instanceof org.bukkit.inventory.PlayerInventory
                    && event.getSlot() >= 0 && event.getSlot() < 36) quickInsert(event);
            return;
        }
        var inventory = player.getInventory();
        var bag = inventory.getItem(menu.bagSlot);
        event.setCancelled(true);
        if (!menu.expected.equals(bag)) return;
        boolean bottom = event.getRawSlot() >= menu.inventory.getSize();
        if (bottom) {
            if (event.getSlot() == menu.bagSlot || event.getHotbarButton() == menu.bagSlot
                    || event.getClick() == ClickType.SWAP_OFFHAND && menu.bagSlot == 40
                    || event.getAction() == InventoryAction.COLLECT_TO_CURSOR) return;
            if (!event.isShiftClick()) {
                event.setCancelled(false);
                return;
            }
            var flowers = event.getCurrentItem();
            Integer slot = FLOWER_SLOTS.get(BotaniaItems.idOf(flowers));
            if (slot == null) return;
            int moved = insert(bag, slot, flowers, flowers.getAmount());
            if (moved == 0) return;
            event.setCurrentItem(flowers.asQuantity(flowers.getAmount() - moved));
        } else {
            int raw = event.getRawSlot();
            if (raw < 0 || raw % 9 == 8) return;
            int slot = raw / 9 * 8 + raw % 9;
            var stored = get(contents(bag), slot);
            var cursor = event.getCursor();
            if (event.isShiftClick() && !stored.isEmpty()) {
                var remaining = inventory.addItem(stored.clone());
                write(bag, slot, remaining.getOrDefault(0, ItemStack.empty()));
            } else if (event.getClick() == ClickType.LEFT || event.getClick() == ClickType.RIGHT) {
                boolean right = event.getClick() == ClickType.RIGHT;
                if (cursor.isEmpty() && !stored.isEmpty()) {
                    int taken = right ? (stored.getAmount() + 1) / 2 : stored.getAmount();
                    write(bag, slot, stored.asQuantity(stored.getAmount() - taken));
                    event.getView().setCursor(stored.asQuantity(taken));
                } else if (FLOWER_SLOTS.getOrDefault(BotaniaItems.idOf(cursor), -1) == slot) {
                    int moved = insert(bag, slot, cursor, right ? 1 : cursor.getAmount());
                    event.getView().setCursor(cursor.asQuantity(cursor.getAmount() - moved));
                } else return;
            } else return;
        }
        inventory.setItem(menu.bagSlot, bag);
        menu.refresh(bag);
    }

    private static void quickInsert(InventoryClickEvent event) {
        var cursor = event.getCursor();
        var current = event.getCurrentItem();
        boolean bagOnCursor = BotaniaItems.isAny(cursor, ID);
        var bag = bagOnCursor ? cursor : current;
        var flowers = bagOnCursor ? current : cursor;
        Integer slot = FLOWER_SLOTS.get(BotaniaItems.idOf(flowers));
        if (slot == null || !BotaniaItems.isAny(bag, ID) || bag.getAmount() != 1) return;
        var updated = bag.clone();
        if (insert(updated, slot, flowers, flowers.getAmount()) != flowers.getAmount()) return;
        event.setCancelled(true);
        event.getView().setCursor(bagOnCursor ? updated : ItemStack.empty());
        event.setCurrentItem(bagOnCursor ? null : updated);
    }

    @EventHandler(ignoreCancelled = true)
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Menu menu
                && event.getRawSlots().stream().anyMatch(raw -> raw < menu.inventory.getSize()
                || event.getView().convertSlot(raw) == menu.bagSlot)) event.setCancelled(true);
    }

    private static final class Menu implements InventoryHolder {
        final int bagSlot;
        final Inventory inventory;
        final ItemStack[] hints = new ItemStack[SIZE];
        ItemStack expected;

        Menu(int bagSlot, ItemStack bag) {
            this.bagSlot = bagSlot;
            inventory = Bukkit.createInventory(this, 36, bag.effectiveName());
            for (int i = 8; i < 36; i += 9) inventory.setItem(i, ItemStack.of(Material.GRAY_STAINED_GLASS_PANE));
            FLOWER_SLOTS.forEach((id, slot) -> {
                var color = DyeColor.getByWoolData((byte) (slot % 16));
                var hint = ItemStack.of(Material.valueOf(color.name() + "_STAINED_GLASS_PANE"));
                hint.editMeta(meta -> meta.displayName(Component.text("空位 · ").append(BotaniaItems.create(id).effectiveName())));
                hints[slot] = hint;
            });
            refresh(bag);
        }

        void refresh(ItemStack bag) {
            expected = bag.clone();
            var stacks = contents(bag);
            for (int i = 0; i < SIZE; i++) {
                var stack = get(stacks, i);
                inventory.setItem(i / 8 * 9 + i % 8, stack.isEmpty() ? hints[i] : stack);
            }
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
