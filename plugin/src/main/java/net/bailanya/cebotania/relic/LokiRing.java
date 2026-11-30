package net.bailanya.cebotania.relic;

import net.bailanya.cebotania.bauble.BaubleEquipment;
import net.bailanya.cebotania.bauble.BaubleMana;
import net.bailanya.cebotania.listener.TerraShatterer;
import net.bailanya.cebotania.platform.Platform;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class LokiRing implements Listener {
    private static final int MAX_OFFSETS = 1023;
    private static final NamespacedKey OFFSETS = new NamespacedKey("cebotania", "loki_offsets");
    private final BaubleEquipment equipment;
    private final Map<UUID, Selection> selections = new HashMap<>();
    private boolean replaying;

    public LokiRing(BaubleEquipment equipment) {
        this.equipment = equipment;
    }

    public void clearSelection(Player player) {
        selections.remove(player.getUniqueId());
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        clearSelection(event.getPlayer());
    }

    @EventHandler
    public void changeWorld(PlayerChangedWorldEvent event) {
        clearSelection(event.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void death(PlayerDeathEvent event) {
        clearSelection(event.getEntity());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void interact(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        Block hit = event.getClickedBlock();
        if (replaying || event.getAction() != Action.RIGHT_CLICK_BLOCK || hit == null || hand == null
                || !player.isSneaking() || player.getGameMode() == GameMode.SPECTATOR
                || event.useInteractedBlock() == Event.Result.DENY) return;
        var cePlayer = BukkitAdaptor.adapt(player);
        if (cePlayer != null && (cePlayer.isSimulatingInteraction() || cePlayer.hasInteractionInThisTick())) return;
        int slot = equipment.ownedRingSlot(player, RelicDice.LOKI);
        if (slot < 0 || !RelicBlockActions.mayInteract(player, hit)) return;
        var held = player.getInventory().getItem(hand);
        if (held.isEmpty()) {
            if (hand == EquipmentSlot.HAND) {
                event.setCancelled(true);
                select(player, slot, hit);
            }
            return;
        }
        if (event.useItemInHand() == Event.Result.DENY || TerraShatterer.isShatterer(held)
                || selections.containsKey(player.getUniqueId())) return;
        List<Offset> offsets = offsets(player, slot);
        int count = offsets.size();
        if (count == 0) return;
        int cost = count > 10 ? count : Math.min(count, (int) Math.exp(count * 0.25));
        var point = event.getInteractionPoint();
        Vector relativeHit = point == null ? new Vector(0.5, 0.5, 0.5)
                : point.toVector().subtract(hit.getLocation().toVector());
        String heldId = BotaniaItems.idOf(held);
        replaying = true;
        try {
            for (Offset offset : offsets) {
                var current = player.getInventory().getItem(hand);
                if (current.isEmpty() || current.getType() != held.getType()
                        || !heldId.equals(BotaniaItems.idOf(current))
                        || !BaubleMana.request(player, equipment, cost, false)) break;
                Block target = offset.from(hit);
                if (RelicBlockActions.useOn(player, hand, target, event.getBlockFace(), relativeHit)) {
                    if (!BaubleMana.request(player, equipment, cost, true)) break;
                }
            }
        } finally {
            replaying = false;
        }
    }

    private void select(Player player, int slot, Block block) {
        UUID id = player.getUniqueId();
        var selection = selections.get(id);
        if (selection == null) {
            selections.put(id, new Selection(block, new LinkedHashSet<>()));
            Platform.send(player, "<gold>已设定洛基原点。空手潜行右键选择其他方块，再点原点确认。");
            return;
        }
        if (selection.origin().equals(block)) {
            var ring = equipment.get(player, slot);
            int[] coordinates = new int[selection.offsets().size() * 3];
            int index = 0;
            for (Offset offset : selection.offsets()) {
                coordinates[index++] = offset.x();
                coordinates[index++] = offset.y();
                coordinates[index++] = offset.z();
            }
            ring.editPersistentDataContainer(data -> data.set(OFFSETS, PersistentDataType.INTEGER_ARRAY, coordinates));
            equipment.set(player, slot, ring);
            clearSelection(player);
            Platform.send(player, "<gold>洛基选点已保存（" + selection.offsets().size() + " 处）。");
            return;
        }
        Block origin = selection.origin();
        var offset = new Offset(block.getX() - origin.getX(), block.getY() - origin.getY(), block.getZ() - origin.getZ());
        if (!selection.offsets().remove(offset)) {
            if (selection.offsets().size() == MAX_OFFSETS) {
                Platform.send(player, "<red>洛基之戒最多可保存 1023 个选点。");
                return;
            }
            selection.offsets().add(offset);
        }
        player.sendActionBar(net.kyori.adventure.text.Component.text("洛基选点 " + selection.offsets().size()));
    }

    public List<Block> miningTargets(Player player, Block origin) {
        if (!player.isSneaking() || selections.containsKey(player.getUniqueId())) return List.of();
        int slot = equipment.ownedRingSlot(player, RelicDice.LOKI);
        return slot < 0 ? List.of() : offsets(player, slot).stream().map(offset -> offset.from(origin)).toList();
    }

    private List<Offset> offsets(Player player, int slot) {
        var ring = equipment.get(player, slot);
        int[] coordinates = ring.getPersistentDataContainer().get(OFFSETS, PersistentDataType.INTEGER_ARRAY);
        if (coordinates == null) return List.of();
        int count = Math.min(coordinates.length / 3, MAX_OFFSETS);
        var offsets = new ArrayList<Offset>(count);
        for (int i = 0; i < count * 3; i += 3) {
            var offset = new Offset(coordinates[i], coordinates[i + 1], coordinates[i + 2]);
            if (offset.x() != 0 || offset.y() != 0 || offset.z() != 0) offsets.add(offset);
        }
        return offsets;
    }

    private record Selection(Block origin, LinkedHashSet<Offset> offsets) {}

    private record Offset(int x, int y, int z) {
        Block from(Block origin) {
            return origin.getRelative(x, y, z);
        }
    }
}
