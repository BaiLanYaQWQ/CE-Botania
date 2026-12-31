package net.bailanya.cebotania.block;

import net.bailanya.cebotania.flower.FlowerLogic;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.item.BukkitItem;
import net.momirealms.craftengine.bukkit.world.WorldlyContainerHolder;
import net.momirealms.craftengine.bukkit.world.inventory.BukkitWorldlyStorageContainer;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

/** One-way hopper input. Only the crate releases items, straight down through its outlet. */
public final class CrateController extends DeviceController {
    private static final BoundingBox OUTLET = new BoundingBox(.375, .75, .375, .625, 1, .625);
    private final boolean crafty;
    private final Slots slots;
    final Object container;
    private Pattern pattern = Pattern.ALL;
    private boolean noMatch;
    private int signal;

    // Top-left anchored just like the nine pattern items. Bit 0 is the upper left slot.
    enum Pattern {
        ALL(0b111_111_111), P1_1(0b000_000_001), P1_2(0b000_001_001), P1_3(0b001_001_001),
        P2_1(0b000_000_011), P2_2(0b000_011_011), P2_3(0b011_011_011),
        P3_1(0b000_000_111), P3_2(0b000_111_111), DONUT(0b111_101_111);

        final int mask;
        final String model;
        Pattern(int mask) {
            this.mask = mask;
            this.model = "crafty_crate_" + (name().startsWith("P") ? name().substring(1) : name().toLowerCase(java.util.Locale.ROOT));
        }
        boolean open(int slot) { return (mask & (1 << slot)) != 0; }

        static Pattern from(String id) {
            return switch (id) {
                case "botania:pattern_1_1" -> P1_1;
                case "botania:pattern_1_2" -> P1_2;
                case "botania:pattern_1_3" -> P1_3;
                case "botania:pattern_2_1" -> P2_1;
                case "botania:pattern_2_2" -> P2_2;
                case "botania:pattern_2_3" -> P2_3;
                case "botania:pattern_3_1" -> P3_1;
                case "botania:pattern_3_2" -> P3_2;
                case "botania:pattern_donut" -> DONUT;
                default -> null;
            };
        }
    }

    CrateController(BlockEntity entity, boolean crafty) {
        super(entity, 0, crafty ? 1 : 0);
        this.crafty = crafty;
        var holder = new WorldlyContainerHolder(player -> {}, () -> new WorldPosition(world().world,
                position().x() + .5, position().y() + .5, position().z() + .5));
        slots = new Slots(holder, crafty);
        container = CraftEngine.instance().platform().createContainer(slots);
        holder.setInventory(CraftInventoryProxy.INSTANCE.newInstance(container));
    }

    private final class Slots extends BukkitWorldlyStorageContainer {
        Slots(WorldlyContainerHolder holder, boolean grid) {
            super(holder, grid ? 9 : 1, true, false);
            if (grid) setMaxStackSize(1);
        }
        @Override public boolean canPlaceItem(int index, Item item) {
            return !crafty || pattern.open(index) && getItem(index).isEmpty();
        }
        @Override public boolean canPlaceItemThroughFace(int index, Item item, Direction side) {
            return canPlaceItem(index, item);
        }
        @Override public boolean canTakeItemThroughFace(int index, Item item, Direction side) { return false; }
        @Override public void setItem(int index, Item item) {
            super.setItem(index, item);
            setChanged();
        }
        @Override public void setChanged() {
            super.setChanged();
            noMatch = false;
            markChanged();
        }
        ItemStack copy(int index) {
            var item = getItem(index);
            return item.isEmpty() ? null : ((BukkitItem) item).getBukkitItem().clone();
        }
    }

    @Override protected String rootKey() { return crafty ? "cebotania:crafty_crate" : "cebotania:open_crate"; }
    public int comparatorSignal() { return signal; }
    public ItemStack contents(int index) { return slots.copy(index); }

    private int nextSlot() {
        for (int i = 0; i < slots.containerSize(); i++) {
            if (pattern.open(i) && slots.getItem(i).isEmpty()) return i;
        }
        return slots.containerSize();
    }

    private void updateSignal() {
        int next = nextSlot();
        if (signal != next) {
            signal = next;
            updateComparators();
        }
    }

    Component status() {
        if (!crafty) return Component.text(slots.isEmpty() ? "花格箱  空" : "花格箱  等待下方腾出空间");
        StringBuilder grid = new StringBuilder("机巧箱  ");
        for (int i = 0; i < 9; i++) {
            if (i == 3 || i == 6) grid.append(" / ");
            var item = contents(i);
            grid.append(!pattern.open(i) ? "×" : item == null ? "□" :
                    BotaniaItems.isAny(item, "botania:placeholder") ? "◇" : "■");
        }
        return Component.text(grid + (noMatch ? "  无匹配配方" : ""));
    }

    private boolean canEject(Block block) {
        if (block.getY() <= block.getWorld().getMinHeight()) return false;
        return !block.getRelative(0, -1, 0).getCollisionShape().overlaps(OUTLET);
    }

    private void eject(Block block, ItemStack stack, boolean delayed) {
        var at = block.getLocation().add(.5, -.25, .5);
        block.getWorld().dropItem(at, stack, item -> {
            item.setVelocity(new Vector());
            item.setPickupDelay(0);
            FlowerLogic.fromCrate(item, delayed);
        });
    }

    @Override public void serverTick() {
        if (!crafty) {
            if (!slots.isEmpty()) {
                var block = block();
                if (canEject(block)) {
                    var item = contents(0);
                    slots.setItem(0, Item.empty());
                    eject(block, item, block.isBlockPowered() || block.isBlockIndirectlyPowered());
                }
            }
            return;
        }
        if (pattern != Pattern.ALL) skin(pattern.model);
        if (!noMatch && nextSlot() == 9) {
            var block = block();
            if (canEject(block)) craft(block, null);
        }
        updateSignal();
    }

    /** Assemble on a copy. The server computes dynamic outputs and container remainders. */
    private void craft(Block block, Player player) {
        var matrix = new ItemStack[9];
        var output = new ArrayList<ItemStack>();
        for (int i = 0; i < matrix.length; i++) {
            var stack = contents(i);
            if (BotaniaItems.isAny(stack, "botania:placeholder")) output.add(stack);
            else matrix[i] = stack;
        }
        var result = player == null ? Bukkit.craftItemResult(matrix, block.getWorld())
                : Bukkit.craftItemResult(matrix, block.getWorld(), player);
        if (result.getResult().isEmpty()) {
            noMatch = true;
            if (player == null) return;
            output.clear();
            for (int i = 0; i < 9; i++) add(output, contents(i));
        } else {
            for (var rest : result.getResultingMatrix()) add(output, rest);
            for (var rest : result.getOverflowItems()) add(output, rest);
            output.add(result.getResult());
        }
        slots.clearContent();
        noMatch = false;
        markChanged();
        for (var stack : output) eject(block, stack, false);
    }

    private static void add(List<ItemStack> output, ItemStack item) {
        if (item != null && !item.isEmpty()) output.add(item);
    }

    @Override boolean interact(Player player, EquipmentSlot hand, ItemStack held) {
        if (!crafty) return false;
        var next = Pattern.from(BotaniaItems.idOf(held));
        var block = block();
        if (next != null && next != pattern) {
            // Never discard ingredients when a new template closes occupied slots.
            for (int i = 0; i < 9; i++) {
                if (!next.open(i) && !slots.getItem(i).isEmpty() && !canEject(block)) return true;
            }
            pattern = next;
            clearParts();
            skin(pattern.model);
            noMatch = false;
            markChanged();
            for (int i = 0; i < 9; i++) {
                if (pattern.open(i) || slots.getItem(i).isEmpty()) continue;
                var item = contents(i);
                slots.setItem(i, Item.empty());
                eject(block, item, false);
            }
        } else if (BotaniaItems.isAny(held, BotaniaItems.WAND)) {
            if (!slots.isEmpty() && canEject(block)) craft(block, player);
        } else return false;
        updateSignal();
        player.sendActionBar(status());
        return true;
    }

    @Override protected void saveExtra(CompoundTag tag) {
        tag.putString("pattern", pattern.name());
        for (int i = 0; i < slots.containerSize(); i++) {
            var item = contents(i);
            if (item != null) tag.putByteArray("slot" + i, item.serializeAsBytes());
        }
    }

    @Override protected void loadExtra(CompoundTag tag) {
        slots.clearContent();
        clearParts();
        pattern = Pattern.ALL;
        for (var value : Pattern.values()) {
            if (value.name().equals(tag.getString("pattern", ""))) pattern = value;
        }
        for (int i = 0; i < slots.containerSize(); i++) {
            byte[] bytes = tag.getByteArray("slot" + i);
            if (bytes != null && bytes.length > 0) slots.setItem(i, BukkitAdaptor.adapt(ItemStack.deserializeBytes(bytes)));
        }
        noMatch = false;
    }

    @Override public void onRemove() {
        var block = block();
        if (block != null) {
            for (int i = 0; i < slots.containerSize(); i++) {
                var stack = contents(i);
                if (stack == null) continue;
                slots.setItem(i, Item.empty());
                block.getWorld().dropItemNaturally(block.getLocation().toCenterLocation(), stack);
            }
        }
        super.onRemove();
    }
}
