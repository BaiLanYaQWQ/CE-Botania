package net.bailanya.cebotania.block;

import net.bailanya.cebotania.core.BotaniaRuntime;
import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;

/** Idle cells have no ticker. All gardens see the old generation until the next server tick. */
public final class CellController extends BlockEntityController {
    static final Key ID = Key.of("botania:cell_block");
    private static final String ROOT = "cebotania:cell";
    static final int DEAD = -1;
    private static final int IDLE = -2;
    private int generation, next = IDLE;
    private BlockPos parent, original;
    private boolean claimed;
    private long due;

    public static void register() {
        BlockBehaviors.register(ID, (definition, section) -> new Behavior(definition));
    }

    private static final class Behavior extends BukkitBlockBehavior implements EntityBlock {
        Behavior(BlockDefinition definition) { super(definition); }
        @Override public void initControllerId(int id) {}
        @Override public BlockEntityController createBlockEntityController(BlockEntity entity) {
            return new CellController(entity);
        }
    }

    private CellController(BlockEntity entity) { super(entity); }

    static CellController at(CEWorld storage, BlockPos pos) {
        var entity = storage.getBlockEntityAtIfLoaded(pos, false);
        return entity == null ? null : entity.controller.get(CellController.class, 0);
    }

    public int generation() { return generation; }
    public BlockPos parent() { return parent; }

    void claim(BlockPos flower) {
        if (claimed) return;
        parent = flower;
        original = blockEntity().pos;
    }

    void advance(BlockPos flower, int value, long time, boolean newborn) {
        var entity = blockEntity();
        if (claimed && (!entity.pos.equals(original) || !flower.equals(parent))) {
            CraftEngineBlocks.remove(Platform.blockAt(entity.world, entity.pos), false);
            return;
        }
        if (!claimed) {
            claim(flower);
            claimed = true;
        }
        if (newborn) generation = DEAD;
        next = value;
        due = time + 1;
        entity.world.blockEntityChanged(entity.pos);
        schedule();
    }

    private void schedule() {
        var bus = BotaniaRuntime.tickBus();
        if (next != IDLE && bus != null) bus.scheduleCell(this);
    }

    public boolean applyPending() {
        var entity = blockEntity();
        if (next == IDLE || entity == null || entity.world == null || entity.world.getBlockEntityAtIfLoaded(entity.pos, false) != entity) return true;
        var world = Platform.bukkit(entity.world);
        if (world == null) return true;
        if (world.getGameTime() < due) return false;
        generation = next;
        next = IDLE;
        if (generation == DEAD) CraftEngineBlocks.remove(world.getBlockAt(entity.pos.x(), entity.pos.y(), entity.pos.z()), false);
        else entity.world.blockEntityChanged(entity.pos);
        return true;
    }

    @Override public void onLoad() { schedule(); }

    @Override public void saveCustomData(CompoundTag root) {
        var data = new CompoundTag();
        data.putInt("generation", generation);
        if (claimed) {
            data.putLong("parent", parent.asLong());
            data.putLong("original", original.asLong());
        }
        if (next != IDLE) {
            data.putInt("next", next);
            data.putLong("due", due);
        }
        root.put(ROOT, data);
    }

    @Override public void loadCustomData(CompoundTag root) {
        var data = root.getCompound(ROOT);
        if (data == null) return;
        generation = Math.clamp(data.getInt("generation", 0), DEAD, 100);
        claimed = data.containsKey("parent") && data.containsKey("original");
        parent = claimed ? BlockPos.of(data.getLong("parent")) : null;
        original = claimed ? BlockPos.of(data.getLong("original")) : null;
        next = Math.clamp(data.getInt("next", IDLE), IDLE, 100);
        due = data.getLong("due", 0L);
        schedule();
    }
}
