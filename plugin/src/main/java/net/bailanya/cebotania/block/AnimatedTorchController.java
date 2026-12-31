package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;

/** Rotates its strong power output when a neighbouring hourglass flips or a burst hits. */
public final class AnimatedTorchController extends DeviceController {
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final String[] MODES = {"反向", "顺时针", "随机"};
    private int side = -1, mode, turns, remaining;
    private boolean initialized;

    @Override String bodyVariant() {
        return "animated_torch";
    }

    public AnimatedTorchController(BlockEntity entity) { super(entity, 0, 1); }

    @Override protected String rootKey() { return "cebotania:animated_torch"; }
    private int side() {
        if (side < 0) {
            side = switch (facing()) { case EAST -> 1; case SOUTH -> 2; case WEST -> 3; default -> 0; };
        }
        return side;
    }
    public Direction orientation() { return SIDES[side()]; }
    @Override int signal(int direction) {
        return remaining == 0 && orientation().ordinal() == direction ? 15 : 0;
    }
    @Override int directSignal(int direction) { return signal(direction); }
    @Override public void onBurst() { toggle(); }

    public void toggle() {
        rotate(mode == 0 ? 2 : mode == 1 ? 1 : ThreadLocalRandom.current().nextInt(4));
    }

    private void rotate(int steps) {
        if (remaining > 0) return;
        var old = orientation();
        side = (side + steps) % 4;
        turns = steps;
        remaining = 4;
        notifyPower(old);
        markChanged();
    }

    Component status() { return Component.text("活化红石火把  " + MODES[mode]); }

    @Override boolean interact(Player player, EquipmentSlot hand, ItemStack held) {
        if (BotaniaItems.isAny(held, BotaniaItems.WAND)) {
            mode = (mode + 1) % MODES.length;
            player.sendActionBar(status());
            markChanged();
        } else if (player.isSneaking()) {
            rotate(1);
        } else return false;
        return true;
    }

    @Override public void serverTick() {
        var block = block();
        if (block == null) return;
        if (!initialized) {
            initialized = true;
            notifyPower(orientation());
        }
        boolean turning = remaining > 0;
        if (turning) {
            if (--remaining == 0) notifyPower(orientation());
            markChanged();
        }
        var part = display(0, block, "botania:render/animated_torch", true);
        if (turning || part.getTicksLived() <= 1) {
            // Direction is measured from the powered block back to the torch.
            float angle = angle();
            pose(part, new Vector3f(), new Quaternionf().rotateY(angle), new Vector3f(1), turning ? 1 : 0);
        }
        if (turning || ThreadLocalRandom.current().nextInt(10) == 0) {
            var tip = new Vector3f(0, -.25f, .35f).rotateY(angle());
            var at = block.getLocation().toCenterLocation().add(tip.x, tip.y, tip.z);
            block.getWorld().spawnParticle(Particle.DUST, at, turning ? 3 : 1, .025, .025, .025, 0,
                    new Particle.DustOptions(Color.RED, .7f));
        }
    }

    private float angle() {
        return (float) Math.toRadians(-90 * (side() - turns * remaining / 4f));
    }

    @Override protected void saveExtra(CompoundTag tag) {
        tag.putInt("side", side());
        tag.putInt("mode", mode);
        tag.putInt("turns", turns);
        tag.putInt("remaining", remaining);
    }
    @Override protected void loadExtra(CompoundTag tag) {
        side = tag.getInt("side", -1);
        mode = tag.getInt("mode", 0);
        turns = tag.getInt("turns", 0);
        remaining = tag.getInt("remaining", 0);
    }
}
