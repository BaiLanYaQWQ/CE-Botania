package net.bailanya.cebotania.bauble;

import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.core.TickBus;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.Set;
import java.util.UUID;

/** 每刻为已佩戴磁化指环的玩家吸引附近掉落物，拾取仍由服务端处理。 */
public final class MagnetRings implements Runnable, Listener {
    private static final int NORMAL_RANGE = 6;
    private static final int GREATER_RANGE = 16;
    private static final int DROP_COOLDOWN = 100;
    private static final int PICKUP_DELAY_LIMIT = 40;
    private static final int MAX_ITEMS_PER_TICK = 201;
    private static final double PULL_SPEED = 0.45;
    private static final Set<String> PROTECTED_BLOCKS = Set.of(
            "botania:mana_pool", "botania:creative_pool", "botania:diluted_pool",
            "botania:fabulous_pool", "botania:terra_plate", "botania:runic_altar");

    private static final NamespacedKey COOLDOWN = new NamespacedKey("cebotania", "magnet_cooldown");
    private final BaubleEquipment equipment;

    public MagnetRings(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            tick(player);
        }
    }

    public void tick(Player player) {
        if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        TickBus bus = BotaniaRuntime.tickBus();
        for (int slot = 0; slot < 2; slot++) {
            int range = range(this.equipment.equippedId(player, slot));
            if (range == 0) {
                continue;
            }
            Location target = player.getLocation();
            if (bus != null && bus.suppressesMagnets(target)) {
                return;
            }
            ItemStack ring = this.equipment.get(player, slot);
            int cooldown = ring.getPersistentDataContainer().getOrDefault(COOLDOWN, PersistentDataType.INTEGER, 0);
            if (cooldown > 0) {
                storeCooldown(player, slot, ring, cooldown - 1);
            } else if (!player.isSneaking()) {
                attract(player, target, range, bus);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        for (int slot = 0; slot < 2; slot++) {
            if (range(this.equipment.equippedId(player, slot)) > 0) {
                storeCooldown(player, slot, this.equipment.get(player, slot), DROP_COOLDOWN);
                return;
            }
        }
    }

    private void storeCooldown(Player player, int slot, ItemStack ring, int ticks) {
        ring.editPersistentDataContainer(data -> {
            if (ticks == 0) {
                data.remove(COOLDOWN);
            } else {
                data.set(COOLDOWN, PersistentDataType.INTEGER, ticks);
            }
        });
        this.equipment.set(player, slot, ring);
    }

    private static int range(String id) {
        return switch (id) {
            case BaubleEquipment.MAGNET_RING -> NORMAL_RANGE;
            case BaubleEquipment.GREATER_MAGNET_RING -> GREATER_RANGE;
            case null, default -> 0;
        };
    }

    private static void attract(Player player, Location target, int range, TickBus bus) {
        UUID playerId = player.getUniqueId();
        target.add(0, 0.75, 0);
        var targetPosition = target.toVector();
        int pulled = 0;
        for (Item item : player.getWorld().getNearbyEntitiesByType(Item.class, target, range)) {
            var location = item.getLocation();
            if (!canPull(item, playerId, location)
                    || (bus != null && bus.suppressesMagnets(location))) {
                continue;
            }
            var center = item.getBoundingBox().getCenter();
            var motion = targetPosition.clone().subtract(center);
            if (motion.lengthSquared() > 1.0) {
                motion.normalize();
            }
            item.setVelocity(motion.multiply(PULL_SPEED));
            if (++pulled >= MAX_ITEMS_PER_TICK) {
                break;
            }
        }
    }

    private static boolean canPull(Item item, UUID playerId, Location location) {
        UUID owner = item.getOwner();
        if (!item.isValid() || item.isDead() || !item.canPlayerPickup() || item.getPickupDelay() >= PICKUP_DELAY_LIMIT
                || (owner != null && !owner.equals(playerId))
                || MagnetItemFilter.protects(item.getItemStack())) {
            return false;
        }
        Block block = location.getBlock();
        return !protectedBlock(block) && !protectedBlock(block.getRelative(BlockFace.DOWN));
    }

    private static boolean protectedBlock(Block block) {
        var state = CraftEngineBlocks.getCustomBlockState(block);
        return state != null && !state.isEmpty()
                && PROTECTED_BLOCKS.contains(state.owner().value().id().asString());
    }
}
