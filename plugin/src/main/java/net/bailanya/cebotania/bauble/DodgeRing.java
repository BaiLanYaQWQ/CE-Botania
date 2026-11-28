package net.bailanya.cebotania.bauble;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Input;
import org.bukkit.NamespacedKey;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 连按两次同一方向键，佩戴闪避指环的玩家会向该方向冲刺。 */
public final class DodgeRing implements Listener, Runnable {

    private static final NamespacedKey COOLDOWN = new NamespacedKey("cebotania", "dodge_cooldown");
    private static final int TAP_WINDOW = 5;
    private static final int COOLDOWN_TICKS = 20;
    private static final double SPEED = 1.25;

    private final BaubleEquipment equipment;
    private final Map<UUID, EnumMap<Direction, Integer>> lastPresses = new HashMap<>();

    public DodgeRing(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    @EventHandler
    public void onInput(PlayerInputEvent event) {
        Player player = event.getPlayer();
        int slot = firstRingSlot(player);
        if (slot < 0 || player.isDead() || player.getGameMode() == GameMode.SPECTATOR) {
            this.lastPresses.remove(player.getUniqueId());
            return;
        }

        // PlayerInputEvent 在服务端替换上一次输入之前触发。
        Direction direction = risingDirection(player.getCurrentInput(), event.getInput());
        if (direction == null) {
            return;
        }
        ItemStack ring = this.equipment.get(player, slot);
        if (ring == null || remaining(ring) > 0) {
            return;
        }

        int now = Bukkit.getCurrentTick();
        var presses = this.lastPresses.computeIfAbsent(player.getUniqueId(), id -> new EnumMap<>(Direction.class));
        Integer previous = presses.put(direction, now);
        if (previous == null || Integer.compareUnsigned(now - previous, TAP_WINDOW) >= 0
                || player.isFlying() || !player.isOnGround()) {
            return;
        }

        storeCooldown(player, slot, ring, COOLDOWN_TICKS);
        presses.clear();
        player.setVelocity(direction.velocity(player.getYaw()));
        applyExhaustion(player);
        player.getWorld().playSound(player.getLocation(), "botania:dash", SoundCategory.PLAYERS, 1f, 1f);
    }

    private static Direction risingDirection(Input previous, Input input) {
        if (input.isLeft() && !previous.isLeft()) {
            return Direction.LEFT;
        }
        if (input.isRight() && !previous.isRight()) {
            return Direction.RIGHT;
        }
        if (input.isForward() && !previous.isForward()) {
            return Direction.FORWARD;
        }
        if (input.isBackward() && !previous.isBackward()) {
            return Direction.BACKWARD;
        }
        return null;
    }

    private int firstRingSlot(Player player) {
        for (int slot = 0; slot < 2; slot++) {
            if (BaubleEquipment.DODGE_RING.equals(this.equipment.equippedId(player, slot))) {
                return slot;
            }
        }
        return -1;
    }

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            tick(player);
        }
    }

    public void tick(Player player) {
        if (player.isDead() || !this.equipment.hasEquipped(player, BaubleEquipment.DODGE_RING)) {
            this.lastPresses.remove(player.getUniqueId());
            return;
        }
        for (int slot = 0; slot < 2; slot++) {
            if (!BaubleEquipment.DODGE_RING.equals(this.equipment.equippedId(player, slot))) {
                continue;
            }
            var ring = this.equipment.get(player, slot);
            if (ring != null) {
                int ticks = remaining(ring);
                if (ticks > 0) {
                    storeCooldown(player, slot, ring, ticks - 1);
                }
            }
        }
    }

    private static int remaining(ItemStack ring) {
        return ring.getPersistentDataContainer().getOrDefault(COOLDOWN, PersistentDataType.INTEGER, 0);
    }

    private void storeCooldown(Player player, int slot, ItemStack ring, int ticks) {
        ring.editPersistentDataContainer(data -> {
            if (ticks > 0) {
                data.set(COOLDOWN, PersistentDataType.INTEGER, ticks);
            } else {
                data.remove(COOLDOWN);
            }
        });
        this.equipment.set(player, slot, ring);
    }

    private static void applyExhaustion(Player player) {
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        var event = new EntityExhaustionEvent(player, EntityExhaustionEvent.ExhaustionReason.UNKNOWN, 0.3f);
        if (event.callEvent()) {
            player.setExhaustion(Math.min(40.0f, player.getExhaustion() + event.getExhaustion()));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        this.lastPresses.remove(event.getPlayer().getUniqueId());
    }

    private enum Direction {
        LEFT(1, 0),
        RIGHT(-1, 0),
        FORWARD(0, 1),
        BACKWARD(0, -1);

        private final int left;
        private final int forward;

        Direction(int left, int forward) {
            this.left = left;
            this.forward = forward;
        }

        Vector velocity(float yawDegrees) {
            double yaw = Math.toRadians(yawDegrees);
            double sin = Math.sin(yaw);
            double cos = Math.cos(yaw);
            return new Vector(SPEED * (this.left * cos - this.forward * sin), 0,
                    SPEED * (this.left * sin + this.forward * cos));
        }
    }
}
