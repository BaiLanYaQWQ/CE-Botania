package net.bailanya.cebotania.block;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.entity.Animals;
import org.bukkit.util.BoundingBox;

/** Only the mode is persistent. Recount after a load, including the initial zero. */
public final class ForestEyeController extends DeviceController {
    private enum Mode {
        ALL("全部动物"), ADULTS("成年动物"), BABIES("幼年动物");
        final String label;
        Mode(String label) { this.label = label; }
    }

    private Mode mode = Mode.ALL;
    private int count = -1;

    ForestEyeController(BlockEntity entity) { super(entity, 0, 0); }

    @Override protected String rootKey() { return "cebotania:forest_eye"; }
    @Override String bodyVariant() { return "forest_eye"; }
    public int comparatorSignal() { return Math.max(0, count); }
    Component status() { return Component.text("远古之眼  " + mode.label + "  " + comparatorSignal() + "/15"); }

    void cycle() {
        mode = Mode.values()[(mode.ordinal() + 1) % Mode.values().length];
        markChanged();
        serverTick();
    }

    @Override public void serverTick() {
        var eye = block();
        var area = BoundingBox.of(eye).expand(6);
        int total = 0;
        for (var entity : eye.getWorld().getNearbyEntities(area, e -> e instanceof Animals)) {
            var animal = (Animals) entity;
            if (animal.isDead() || mode != Mode.ALL && animal.isAdult() != (mode == Mode.ADULTS)) continue;
            if (++total == 15) break;
        }
        if (total != count) {
            count = total;
            updateComparators();
        }
    }

    @Override protected void saveExtra(CompoundTag tag) { tag.putString("mode", mode.name()); }
    @Override protected void loadExtra(CompoundTag tag) {
        String saved = tag.getString("mode", "");
        for (Mode candidate : Mode.values()) if (candidate.name().equals(saved)) mode = candidate;
    }
}
