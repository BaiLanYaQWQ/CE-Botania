package net.bailanya.cebotania.block;

import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;

/** A real burst trips a four-tick monostable. Subsequent hits cannot extend it. */
public final class ManaDetectorController extends DeviceController {
    private long offAt;

    ManaDetectorController(BlockEntity entity) { super(entity, 0, 1); }

    @Override protected String rootKey() { return "cebotania:mana_detector"; }
    @Override int signal(int side) { return offAt > 0 ? 15 : 0; }

    @Override void onBurst() {
        if (offAt != 0) return;
        offAt = block().getWorld().getGameTime() + 4;
        markChanged();
        notifyPower();
        skin("mana_detector_powered");
    }

    @Override public void serverTick() {
        if (offAt == 0) return;
        if (block().getWorld().getGameTime() < offAt) {
            skin("mana_detector_powered");
            return;
        }
        offAt = 0;
        clearParts();
        markChanged();
        notifyPower();
    }

    @Override protected void saveExtra(CompoundTag tag) { tag.putLong("offAt", offAt); }
    @Override protected void loadExtra(CompoundTag tag) { offAt = Math.max(0, tag.getLong("offAt", 0)); }
}
