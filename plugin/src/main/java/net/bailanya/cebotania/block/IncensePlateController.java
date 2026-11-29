package net.bailanya.cebotania.block;

import net.bailanya.cebotania.brew.BrewEffects;
import net.bailanya.cebotania.brew.BrewItems;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.Platform;
import net.bailanya.cebotania.recipe.Brew;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.item.BukkitItem;
import net.momirealms.craftengine.bukkit.world.WorldlyContainerHolder;
import net.momirealms.craftengine.bukkit.world.inventory.BukkitWorldlyStorageContainer;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Color;
import org.bukkit.GameEvent;
import org.bukkit.SoundCategory;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;

import java.util.concurrent.ThreadLocalRandom;

public final class IncensePlateController extends ManaBlockController {
    private final Slot slot;
    final Object container;
    private Brew brew;
    // -1 = unlit; zero is the final, still-burning tick before the stick is consumed.
    private int remaining = -1;
    private ItemDisplay display;

    public IncensePlateController(BlockEntity entity) {
        super(entity, 0);
        var holder = new WorldlyContainerHolder(player -> {}, () -> new WorldPosition(world().world,
                position().x() + .5, position().y() + .5, position().z() + .5));
        slot = new Slot(holder);
        container = CraftEngine.instance().platform().createContainer(slot);
        holder.setInventory(CraftInventoryProxy.INSTANCE.newInstance(container));
    }

    /** Players, hoppers and chunk saves all read this one slot. Hoppers may only insert infused sticks. */
    private final class Slot extends BukkitWorldlyStorageContainer {
        Slot(WorldlyContainerHolder owner) { super(owner, 1, true, false); }

        @Override public boolean canPlaceItem(int index, Item item) {
            return isEmpty() && item instanceof BukkitItem input && accepts(input.getBukkitItem());
        }
        @Override public boolean canPlaceItemThroughFace(int index, Item item, Direction side) {
            return canPlaceItem(index, item);
        }
        @Override public void setItem(int index, Item item) {
            if (!item.isEmpty() && !canPlaceItem(index, item)) return;
            restore(item.isEmpty() ? null : ((BukkitItem) item).getBukkitItem());
            remaining = -1;
            changed();
        }
        @Override public void clearContent() { clear(); }
        void restore(ItemStack stack) {
            brew = stack == null ? null : BrewItems.brew(stack);
            super.setItem(0, stack == null ? Item.empty() : BukkitAdaptor.adapt(stack.asOne()));
            removeDisplay();
        }
        ItemStack stick() { return ((BukkitItem) getItem(0)).getBukkitItem(); }
    }

    private boolean accepts(ItemStack held) {
        if (!BotaniaItems.isAny(held, BrewItems.INCENSE)) return false;
        var infusion = BrewItems.brew(held);
        return infusion != null && infusion.incense();
    }
    @Override protected String rootKey() { return "cebotania:incense_plate"; }

    public int signal() { return remaining >= 0 ? 2 : slot.isEmpty() ? 0 : 1; }

    public boolean placeStick(ItemStack held) {
        if (!slot.isEmpty() || !accepts(held)) return false;
        slot.restore(held);
        changed();
        return true;
    }

    ItemStack withdraw() {
        if (remaining >= 0 || slot.isEmpty()) return null;
        var previous = slot.stick();
        clear();
        return previous;
    }

    private void clear() {
        slot.restore(null);
        remaining = -1;
        changed();
    }

    private void changed() {
        markChanged();
        updateComparators();
    }

    public void ignite(Block block) {
        if (signal() != 1) return;
        if (wet(block)) {
            extinguish(block);
            return;
        }
        remaining = brew.effects().getFirst().duration() * BrewItems.INCENSE_DURATION;
        block.getWorld().playSound(block.getLocation(), "botania:incense_plate_ignite", SoundCategory.BLOCKS, .5f, 1.75f);
        block.getWorld().sendGameEvent(null, GameEvent.BLOCK_ACTIVATE, block.getLocation().toVector());
        changed();
    }

    private boolean wet(Block block) {
        var state = CraftEngineBlocks.getCustomBlockState(block);
        return state != null && Boolean.TRUE.equals(state.get(state.<Boolean>getProperty("waterlogged")));
    }

    private static void extinguish(Block block) {
        var at = block.getLocation().add(.5, .5, .5);
        block.getWorld().spawnParticle(Particle.SMOKE, at, 4, .2, .1, .2, .02);
        block.getWorld().playSound(at, Sound.BLOCK_FIRE_EXTINGUISH, .1f, 1);
    }

    @Override public void serverTick() {
        if (brew == null) return;
        Block block = Platform.blockAt(world(), position());
        if (block == null) return;
        if (display == null || !display.isValid()) showStick(block);
        if (remaining < 0) return;
        if (remaining == 0) {
            clear();
            block.getWorld().sendGameEvent(null, GameEvent.BLOCK_DEACTIVATE, block.getLocation().toVector());
            return;
        }
        if (remaining > 1 && wet(block)) {
            remaining = 1;
            extinguish(block);
        }
        remaining--;
        markChanged();
        var center = block.getLocation().toCenterLocation();
        var world = block.getWorld();
        var bounds = BoundingBox.of(center, 32, 32, 32);
        for (var entity : world.getNearbyEntities(bounds, e -> e instanceof Player)) {
            BrewEffects.incense((Player) entity, brew.effects().getFirst());
        }
        world.spawnParticle(Particle.DUST, center, 1, .07, .03, .07, 0,
                new Particle.DustOptions(Color.fromRGB(brew.color()), .5f));
        if (ThreadLocalRandom.current().nextInt(20) == 0)
            world.playSound(center, Sound.BLOCK_FIRE_AMBIENT, .1f, 1);
    }

    private void showStick(Block block) {
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null) return;
        Direction facing = state.get(state.<Direction>getProperty("facing"));
        int angle = switch (facing) { case WEST -> 90; case SOUTH -> 180; case EAST -> 270; default -> 0; };
        double radians = Math.toRadians(angle);
        var at = block.getLocation().add(.5 - .11 * Math.cos(radians), .15, .5 + .11 * Math.sin(radians));
        display = block.getWorld().spawn(at, ItemDisplay.class, entity -> {
            entity.setPersistent(false);
            entity.setItemStack(slot.stick());
            entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
            var transform = entity.getTransformation();
            transform.getLeftRotation().rotateY((float) radians);
            transform.getScale().set(.6f);
            entity.setTransformation(transform);
        });
    }

    private void removeDisplay() {
        if (display != null) display.remove();
        display = null;
    }

    @Override public void onUnload() { removeDisplay(); super.onUnload(); }
    @Override public void onRemove() {
        var block = Platform.blockAt(world(), position());
        if (block != null && signal() == 1) block.getWorld().dropItemNaturally(block.getLocation(), slot.stick());
        slot.restore(null);
        super.onRemove();
    }
    @Override protected void saveExtra(CompoundTag tag) {
        if (!slot.isEmpty()) tag.putByteArray("stick", slot.stick().serializeAsBytes());
        tag.putInt("remaining", remaining);
    }
    @Override protected void loadExtra(CompoundTag tag) {
        byte[] bytes = tag.getByteArray("stick");
        var stick = bytes == null || bytes.length == 0 ? null : ItemStack.deserializeBytes(bytes);
        slot.restore(accepts(stick) ? stick : null);
        remaining = slot.isEmpty() ? -1 : tag.getInt("remaining", -1);
    }
}
