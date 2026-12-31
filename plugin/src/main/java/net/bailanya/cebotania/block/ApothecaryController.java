package net.bailanya.cebotania.block;

import net.bailanya.cebotania.core.BotaniaRuntime;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.List;

/** The basin and water surface are two native CE variants of the same persistent furniture. */
public final class ApothecaryController extends FurnitureController {
    public static final Key ID = Key.of("botania", "apothecary_default");
    private static final Key WET_BLOCK = Key.of("botania", "apothecary_default_water");
    private static final String ROOT = "cebotania:apothecary";
    private final List<String> items = new ArrayList<>();
    private Block block;
    private int bubbleTick;

    ApothecaryController(Furniture furniture) { super(furniture); }

    public static boolean isLegacy(Key key) { return ID.equals(key) || WET_BLOCK.equals(key); }

    public static ApothecaryController at(Block block) {
        var bus = BotaniaRuntime.tickBus();
        return bus == null ? null : bus.apothecary(block);
    }

    public static ApothecaryController place(Location site, boolean wet) {
        var block = site.getBlock();
        if (at(block) != null) return null;
        var placed = CraftEngineFurniture.place(block.getLocation().add(.5, 0, .5), ID, wet ? "water" : "ground", false);
        if (placed == null) return null;
        var result = placed.controller.get(ApothecaryController.class, 0);
        if (result == null) CraftEngineFurniture.remove(placed, false, false);
        return result;
    }

    @Override public void onLoad() {
        block = ((BukkitFurniture) furniture).location().getBlock();
        var bus = BotaniaRuntime.tickBus();
        if (bus != null) bus.register(block, this);
    }

    @Override public void onUnload() {
        var bus = BotaniaRuntime.tickBus();
        if (bus != null && block != null) bus.unregister(block, this);
    }

    @Override public void postRemove(Player player) { onUnload(); }

    public boolean hasWater() { return "water".equals(furniture.currentVariant().name()); }
    public List<String> items() { return List.copyOf(items); }
    Location center() { return block.getLocation().add(.5, .8, .5); }

    boolean water(boolean wet) {
        if (hasWater() != wet && !furniture.setVariant(wet ? "water" : "ground")) return false;
        if (!wet) items.clear();
        furniture.setUnsaved();
        return true;
    }

    void addItem(String id) {
        items.add(id);
        furniture.setUnsaved();
    }

    String popItem() {
        if (items.isEmpty()) return null;
        furniture.setUnsaved();
        return items.removeLast();
    }

    public void serverTick() {
        if (!furniture.isValid()) {
            onUnload();
            return;
        }
        if (hasWater() && ++bubbleTick % 15 == 0) {
            block.getWorld().spawnParticle(Particle.BUBBLE_POP, center(), 2, .16, .025, .16, .005);
        }
    }

    @Override public void saveCustomData(CompoundTag root) {
        var tag = new CompoundTag();
        tag.putByte("water", (byte) (hasWater() ? 1 : 0));
        tag.putString("items", String.join(",", items));
        root.put(ROOT, tag);
    }

    @Override public void loadCustomData(CompoundTag root) {
        var tag = root.getCompound(ROOT);
        if (tag == null) return;
        // CE persists the variant. LegacyFurniture selects it from the old block and NBT before placement.
        items.clear();
        for (String part : tag.getString("items", "").split(",")) {
            if (!part.isBlank()) items.add(part.trim());
        }
    }
}
