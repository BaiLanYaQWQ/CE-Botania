package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The CE block owns the saved data. Displays are transient and never store inventory. */
abstract class DeviceController extends MachineController {
    private final ItemDisplay[] parts;

    DeviceController(BlockEntity entity, long capacity, int partCount) {
        super(entity, capacity);
        parts = new ItemDisplay[partCount];
    }

    boolean interact(Player player, EquipmentSlot hand, ItemStack held) { return false; }

    void onBurst() {}
    int signal(int side) { return 0; }
    int directSignal(int side) { return 0; }

    final Block block() {
        return position() == null ? null : Platform.blockAt(world(), position());
    }

    public final Direction facing() {
        var state = blockEntity().blockState();
        return state.get(state.<Direction>getProperty("facing"));
    }

    final void notifyPower() { notifyPower(null); }

    final void notifyPower(Direction strong) {
        var entity = blockEntity();
        if (entity == null || entity.world == null) return;
        var level = CraftWorldProxy.INSTANCE.getWorld(Platform.bukkit(entity.world));
        var origin = BlockStateUtils.getBlockOwner(entity.blockState().customBlockState().minecraftState());
        LevelProxy.INSTANCE.updateNeighborsAt(level, LocationUtils.toBlockPos(entity.pos), origin);
        if (strong != null) {
            LevelProxy.INSTANCE.updateNeighborsAt(level, LocationUtils.toBlockPos(entity.pos.relative(strong.opposite())), origin);
        }
    }

    static void giveBack(Player player, ItemStack stack) {
        player.getInventory().addItem(stack).values().forEach(left ->
                player.getWorld().dropItem(player.getLocation(), left));
    }

    final ItemDisplay display(int index, Block block, String id, boolean lit) {
        if (parts[index] == null || !parts[index].isValid()) {
            parts[index] = createDisplay(block, id, lit);
        }
        return parts[index];
    }

    static ItemDisplay createDisplay(Block block, String id, boolean lit) {
        var stack = BotaniaItems.create(id);
        return block.getWorld().spawn(block.getLocation().toCenterLocation(), ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setItemStack(stack);
            if (lit) d.setBrightness(new Display.Brightness(15, 15));
        });
    }

    // Keep the solid carrier for collision. Only non-default skins need a display.
    final void skin(String model) {
        if (parts[0] != null && parts[0].isValid()) return;
        var part = display(0, block(), "botania:render/" + model, false);
        pose(part, new Vector3f(), new Quaternionf(), new Vector3f(1.002f), 0);
    }

    static void pose(Display part, Vector3f translation, Quaternionf rotation, Vector3f size, int ticks) {
        part.setInterpolationDuration(ticks);
        part.setTransformation(new Transformation(translation, rotation, size, new Quaternionf()));
        part.setInterpolationDelay(0);
    }

    final void clearParts() {
        for (int i = 0; i < parts.length; i++) {
            if (parts[i] != null) parts[i].remove();
            parts[i] = null;
        }
    }

    @Override public void onUnload() { clearParts(); super.onUnload(); }
    @Override public void onRemove() { clearParts(); super.onRemove(); }
}
