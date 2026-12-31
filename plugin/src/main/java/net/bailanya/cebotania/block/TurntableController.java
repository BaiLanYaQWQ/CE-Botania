package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public final class TurntableController extends DeviceController {
    private int speed = 1;
    private boolean backwards;
    private boolean stopped;

    TurntableController(BlockEntity entity) { super(entity, 0, 0); }

    public int step() { return backwards ? -speed : speed; }
    @Override protected String rootKey() { return "cebotania:turntable"; }

    Component status() {
        return Component.text("发射器旋转台  " + (backwards ? "逆时针 " : "顺时针 ") + speed
                + "°/刻" + (stopped ? "  红石暂停" : ""));
    }

    @Override boolean interact(Player player, EquipmentSlot hand, ItemStack held) {
        if (!BotaniaItems.isAny(held, BotaniaItems.WAND)) return false;
        if (player.isSneaking()) backwards = !backwards;
        else speed = speed % 6 + 1;
        markChanged();
        player.sendActionBar(status());
        return true;
    }

    @Override public void serverTick() {
        var spreader = SpreaderController.at(world(), position().relative(Direction.UP));
        var block = block();
        stopped = block.isBlockIndirectlyPowered() || block.isBlockPowered();
        if (!stopped && spreader != null) spreader.turn(step());
    }

    @Override protected void saveExtra(CompoundTag tag) {
        tag.putInt("speed", speed);
        tag.putBoolean("backwards", backwards);
    }

    @Override protected void loadExtra(CompoundTag tag) {
        speed = Math.clamp(tag.getInt("speed", 1), 1, 6);
        backwards = tag.getBoolean("backwards", false);
    }
}
