package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.entity.ItemDisplay;

import java.util.ArrayList;
import java.util.List;

/** 方块持有水量和投料，干湿切换只更新临时展示的物品。 */
public final class ApothecaryController extends ManaBlockController {
    public static final Key ID = Key.of("botania", "apothecary_default");
    private static final Key WET_BLOCK = Key.of("botania", "apothecary_default_water");
    private static final String ROOT = "cebotania:apothecary";
    private final List<String> items = new ArrayList<>();
    private boolean wet;
    private boolean renderedWet;
    private ItemDisplay model;
    private int bubbleTick;

    ApothecaryController(BlockEntity entity) {
        super(entity, 0);
        wet = WET_BLOCK.equals(entity.blockState().owner().value().id());
    }

    public static boolean isLegacy(Key key) { return ID.equals(key) || WET_BLOCK.equals(key); }
    @Override protected String rootKey() { return ROOT; }

    public static ApothecaryController at(Block block) {
        var world = BukkitAdaptor.adapt(block.getWorld()).storageWorld();
        var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        var entity = world == null ? null : world.getBlockEntityAtIfLoaded(pos, false);
        return entity == null ? null : entity.controller.get(ApothecaryController.class, 0);
    }

    public static ApothecaryController place(Location site, boolean wet) {
        var block = site.getBlock();
        if (!block.isEmpty() || !CraftEngineBlocks.place(site, ID, false)) return null;
        var result = at(block);
        if (result == null) CraftEngineBlocks.remove(block, false);
        else result.water(wet);
        return result;
    }

    public void clearModel() {
        if (model != null) model.remove();
        model = null;
    }

    @Override public void onRemove() {
        super.onRemove();
        var remaining = List.copyOf(items);
        items.clear();
        if (remaining.isEmpty()) return;
        var at = center();
        for (String id : remaining) {
            var stack = BotaniaItems.create(id);
            if (stack != null) at.getWorld().dropItem(at, stack);
        }
    }

    public boolean hasWater() { return wet; }
    public List<String> items() { return List.copyOf(items); }
    Location center() { return Platform.blockAt(world(), position()).getLocation().add(.5, .8, .5); }

    boolean water(boolean wet) {
        this.wet = wet;
        if (!wet) items.clear();
        markChanged();
        return true;
    }

    void addItem(String id) {
        items.add(id);
        markChanged();
    }

    String popItem() {
        if (items.isEmpty()) return null;
        markChanged();
        return items.removeLast();
    }

    @Override public void serverTick() {
        if (world() == null || world().getBlockEntityAtIfLoaded(position(), false) != blockEntity()) {
            clearModel();
            return;
        }
        var block = Platform.blockAt(world(), position());
        if (block == null) return;
        if (model == null || !model.isValid() || renderedWet != wet) {
            var id = "botania:render/" + (wet ? WET_BLOCK : ID).value();
            if (model == null || !model.isValid()) model = DeviceController.createDisplay(block, id, false);
            else model.setItemStack(BotaniaItems.create(id));
            renderedWet = wet;
        }
        if (wet && ++bubbleTick % 15 == 0) {
            block.getWorld().spawnParticle(Particle.BUBBLE_POP, center(), 2, .16, .025, .16, .005);
        }
    }

    @Override protected void saveExtra(CompoundTag tag) {
        tag.putBoolean("water", wet);
        tag.putString("items", String.join(",", items));
    }

    @Override protected void loadExtra(CompoundTag tag) {
        wet = tag.getBoolean("water", wet);
        items.clear();
        for (String part : tag.getString("items", "").split(",")) {
            if (!part.isBlank()) items.add(part.trim());
        }
    }
}
