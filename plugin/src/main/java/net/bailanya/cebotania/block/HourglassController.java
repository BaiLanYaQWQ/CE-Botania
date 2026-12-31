package net.bailanya.cebotania.block;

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
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** One non-consuming sand stack, or a burst counter when filled with mana powder. */
public final class HourglassController extends DeviceController {
    private final Slot slot;
    final Object container;
    private int time, total, pulse, flipTicks;
    private boolean dust, flipped, locked, moving = true;
    private String material = "";

    @Override String bodyVariant() {
        return "hourglass";
    }

    public HourglassController(BlockEntity entity) {
        super(entity, 0, 3);
        var holder = new WorldlyContainerHolder(player -> {}, () -> new WorldPosition(world().world,
                position().x() + .5, position().y() + .5, position().z() + .5));
        slot = new Slot(holder);
        container = CraftEngine.instance().platform().createContainer(slot);
        holder.setInventory(CraftInventoryProxy.INSTANCE.newInstance(container));
    }

    private static int unit(String id) {
        return switch (id) {
            case "minecraft:sand" -> 20;
            case "minecraft:red_sand" -> 200;
            case "minecraft:soul_sand" -> 1200;
            case "botania:mana_powder" -> 1;
            default -> 0;
        };
    }

    private final class Slot extends BukkitWorldlyStorageContainer {
        Slot(WorldlyContainerHolder holder) { super(holder, 1, true, true); }
        @Override public boolean canPlaceItem(int index, Item item) {
            if (!(item instanceof BukkitItem input)) return false;
            var stack = input.getBukkitItem();
            return unit(BotaniaItems.idOf(stack)) > 0 && (isEmpty() || current().isSimilar(stack));
        }
        @Override public boolean canPlaceItemThroughFace(int index, Item item, Direction side) {
            return canPlaceItem(index, item);
        }
        @Override public boolean canTakeItemThroughFace(int index, Item item, Direction side) { return true; }
        @Override public void setItem(int index, Item item) {
            if (!item.isEmpty() && !(item instanceof BukkitItem input && unit(BotaniaItems.idOf(input.getBukkitItem())) > 0)) return;
            super.setItem(index, item);
            syncStack();
        }
        @Override public void clearContent() { setItem(0, Item.empty()); }
        ItemStack current() { return isEmpty() ? null : ((BukkitItem) getItem(0)).getBukkitItem(); }
    }

    private void syncStack() {
        var stack = slot.current();
        String id = BotaniaItems.idOf(stack);
        int period = stack == null ? 0 : stack.getAmount() * unit(id);
        if (material.equals(id) && period == total) return;
        time = 0;
        material = id;
        total = period;
        dust = id.equals("botania:mana_powder");
        clearParts();
        markChanged();
    }

    public int elapsed() { return time; }
    public int total() { return total; }
    public boolean locked() { return locked; }
    public boolean moving() { return moving; }
    public boolean flipped() { return flipped; }
    public int pulseTicks() { return pulse; }
    @Override protected String rootKey() { return "cebotania:hourglass"; }
    @Override int signal(int side) { return pulse > 0 ? 15 : 0; }

    @Override boolean interact(Player player, EquipmentSlot hand, ItemStack held) {
        if (BotaniaItems.isAny(held, BotaniaItems.WAND)) {
            locked = !locked;
            markChanged();
        } else if (!locked && !slot.isEmpty()) {
            var stack = slot.current().clone();
            slot.clearContent();
            giveBack(player, stack);
        } else if (!locked && unit(BotaniaItems.idOf(held)) != 0) {
            slot.setItem(0, BukkitAdaptor.adapt(held.clone()));
            player.getInventory().setItem(hand, null);
        } else if (!locked) {
            return false;
        }
        player.sendActionBar(status());
        return true;
    }

    public Component status() {
        String values = dust ? time + " / " + total + " 次" : time / 20.0 + " / " + total / 20 + " 秒";
        return Component.text("悬浮沙漏  " + values + (locked ? "  已锁定" : "") + (!moving && !dust ? "  已暂停" : ""));
    }

    @Override public void onBurst() {
        if (dust) time++;
        else moving = !moving;
        markChanged();
    }

    @Override public void serverTick() {
        var block = block();
        if (block == null) return;
        syncStack(); // Hoppers can shrink an existing stack in place.
        boolean active = pulse > 0;
        if (active) pulse--;
        if (flipTicks > 0) flipTicks--;
        if (total > 0) {
            if (!dust && moving) time++;
            if (time >= total) {
                time = 0;
                flipped = !flipped;
                flipTicks = 4;
                if (pulse == 0) pulse = 4;
                for (var dir : Direction.values()) {
                    var entity = world().getBlockEntityAtIfLoaded(position().relative(dir));
                    if (entity == null) continue;
                    var torch = entity.controller.get(AnimatedTorchController.class, 0);
                    if (torch != null) torch.toggle();
                }
            }
        }
        if (active != (pulse > 0)) notifyPower();
        if (active || flipTicks > 0 || total > 0 && !dust && moving) markChanged();
        long tick = block.getWorld().getGameTime();
        if (active || flipTicks > 0 || tick % 2 == 0) render(block, tick);
    }

    private void render(Block block, long tick) {
        var center = new Vector3f((float) Math.cos(tick * .05) * .025f,
                .1f + (float) Math.sin(tick * .04) * .05f, (float) Math.sin(tick * .05) * .025f);
        float degrees = (flipped ? 180 : 0) + flipTicks * 45;
        var rotation = new Quaternionf().rotateZ((float) Math.toRadians(degrees));
        int duration = flipTicks == 0 ? 2 : 1;
        var frame = display(0, block, "botania:render/hourglass", false);
        pose(frame, new Vector3f(0, -1.5f/16, 0).rotate(rotation).add(center), rotation, new Vector3f(1), duration);
        if (total == 0) return;
        float progress = (float) time / total;
        for (int half = 0; half < 2; half++) {
            float fill = Math.max(.001f, (half == 0) == flipped ? progress : 1 - progress);
            var at = new Vector3f(0, (half == 0 ? 1 : -1) * (5 - 2*fill)/16, 0).rotate(rotation).add(center);
            var sand = display(half + 1, block, "botania:render/hourglass_" + material.substring(material.indexOf(':')+1), dust);
            pose(sand, at, rotation, new Vector3f(1, fill, 1), duration);
        }
    }

    @Override protected void saveExtra(CompoundTag tag) {
        if (!slot.isEmpty()) tag.putByteArray("stack", slot.current().serializeAsBytes());
        tag.putInt("time", time);
        tag.putInt("pulse", pulse);
        tag.putInt("flipTicks", flipTicks);
        tag.putBoolean("flipped", flipped);
        tag.putBoolean("moving", moving);
        tag.putBoolean("locked", locked);
    }
    @Override protected void loadExtra(CompoundTag tag) {
        var bytes = tag.getByteArray("stack");
        if (bytes != null && bytes.length != 0) slot.setItem(0, BukkitAdaptor.adapt(ItemStack.deserializeBytes(bytes)));
        time = tag.getInt("time", 0);
        pulse = tag.getInt("pulse", 0);
        flipTicks = tag.getInt("flipTicks", 0);
        flipped = tag.getBoolean("flipped", false);
        moving = tag.getBoolean("moving", true);
        locked = tag.getBoolean("locked", false);
    }
    @Override public void onRemove() {
        var block = block();
        if (block != null && !slot.isEmpty()) {
            var stack = slot.current().clone();
            slot.clearContent();
            block.getWorld().dropItemNaturally(block.getLocation().toCenterLocation(), stack);
        }
        super.onRemove();
    }
}
