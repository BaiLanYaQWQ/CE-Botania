package net.bailanya.cebotania.bauble;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.entity.AbstractHorse;
import org.bukkit.entity.Allay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Merchant;
import org.bukkit.loot.Lootable;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.List;

public final class Spectator {
    static final String ID = "botania:itemfinder";
    private static final int ENTITY_RANGE = 24;
    private static final int BLOCK_RANGE = 12;

    private Spectator() {}

    public static void tick(Player wearer, BaubleEquipment equipment) {
        for (var location : scan(wearer, equipment)) {
            wearer.spawnParticle(Particle.END_ROD, location, 5, 0.28, 0.28, 0.28, 0.004);
        }
    }

    public static List<Location> scan(Player wearer, BaubleEquipment equipment) {
        if (!ID.equals(equipment.equippedId(wearer, BaubleSlot.FACE.ordinal()))) return List.of();
        var main = wearer.getInventory().getItemInMainHand();
        var off = wearer.getInventory().getItemInOffHand();
        var query = new Query(main, off);
        boolean showDrops = wearer.isSneaking();
        if (query.empty() && !showDrops) return List.of();

        var center = wearer.getLocation();
        var world = center.getWorld();
        var bounds = BoundingBox.of(center, ENTITY_RANGE, ENTITY_RANGE, ENTITY_RANGE);
        var matches = new ArrayList<Location>();
        for (var entity : world.getNearbyEntities(bounds, entity -> !entity.equals(wearer))) {
            if (matchesEntity(entity, showDrops, query, equipment)) {
                matches.add(entity.getLocation().add(0, entity.getHeight() / 2, 0));
            }
        }
        if (!query.empty()) scanContainers(center, query, matches);
        return matches;
    }

    private static boolean matchesEntity(Entity entity, boolean showDrops, Query query, BaubleEquipment equipment) {
        if (entity instanceof Item item) return showDrops || query.matches(item.getItemStack());
        if (query.empty() || entity instanceof Lootable loot && loot.getLootTable() != null) return false;
        if (entity instanceof Player player) {
            if (query.matches(player.getInventory())) return true;
            for (var slot : BaubleSlot.ALL) {
                if (query.matches(equipment.get(player, slot.ordinal()))) return true;
            }
        }
        if (entity instanceof Allay allay && query.matches(allay.getEquipment().getItemInMainHand())) return true;
        if (entity instanceof Merchant merchant) {
            for (var trade : merchant.getRecipes()) {
                if (query.matches(trade.getResult())) return true;
                for (var ingredient : trade.getIngredients()) {
                    if (query.matches(ingredient)) return true;
                }
            }
        }
        if (entity instanceof AbstractHorse horse && !horse.isTamed()) return false;
        return entity instanceof InventoryHolder holder && query.matches(holder.getInventory());
    }

    private static void scanContainers(Location center, Query query, List<Location> matches) {
        int x = center.getBlockX();
        int y = center.getBlockY();
        int z = center.getBlockZ();
        var world = center.getWorld();
        for (int cx = (x - BLOCK_RANGE) >> 4; cx <= (x + BLOCK_RANGE) >> 4; cx++) {
            for (int cz = (z - BLOCK_RANGE) >> 4; cz <= (z + BLOCK_RANGE) >> 4; cz++) {
                if (!world.isChunkLoaded(cx, cz)) continue;
                for (var tile : world.getChunkAt(cx, cz).getTileEntities(false)) {
                    if (!(tile instanceof Container container)
                            || Math.abs(tile.getX() - x) > BLOCK_RANGE
                            || Math.abs(tile.getY() - y) > BLOCK_RANGE
                            || Math.abs(tile.getZ() - z) > BLOCK_RANGE
                            || tile instanceof Lootable loot && loot.getLootTable() != null) continue;
                    var inventory = container instanceof Chest chest ? chest.getBlockInventory() : container.getInventory();
                    if (query.matches(inventory)) matches.add(tile.getLocation().add(0.5, 0.5, 0.5));
                }
            }
        }
    }

    private record Query(ItemStack main, ItemStack off) {
        boolean empty() {
            return main.isEmpty() && off.isEmpty();
        }

        boolean matches(ItemStack candidate) {
            return candidate != null && !candidate.isEmpty()
                    && (candidate.isSimilar(main) || candidate.isSimilar(off));
        }

        boolean matches(Inventory inventory) {
            for (var item : inventory.getContents()) {
                if (matches(item)) return true;
            }
            return false;
        }
    }
}
