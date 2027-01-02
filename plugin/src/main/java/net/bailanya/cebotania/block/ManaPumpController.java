package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.entity.ItemDisplay;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ManaPumpController extends DeviceController {
    private static final String HEAD = "botania:render/pump_head";
    private boolean hasCart, hasCartOnTop;
    private int comparator, lastComparator;
    private float innerRingPos, moving;
    private ItemDisplay head;
    private Direction headFacing;

    ManaPumpController(BlockEntity entity) { super(entity, 0, 1); }

    @Override protected String rootKey() { return "cebotania:pump"; }
    public int comparatorSignal() { return comparator; }
    public float innerRingPos() { return innerRingPos; }

    /** 每辆车按北、东、南、西依次结算；前一台泵的结果是下一台泵的输入。 */
    public static int moveAlongTrack(Block rail, int mana) {
        var world = BukkitAdaptor.adapt(rail.getWorld()).storageWorld();
        if (world == null) return mana;
        var pos = new BlockPos(rail.getX(), rail.getY(), rail.getZ());
        for (var dir : ManaPoolModifiers.HORIZONTAL) {
            var pumpPos = pos.relative(dir);
            var entity = world.getBlockEntityAtIfLoaded(pumpPos, false);
            if (entity == null || entity.controller == null) continue;
            var pump = entity.controller.get(ManaPumpController.class, 0);
            if (pump == null) continue;
            var facing = pump.facing();
            if (facing != dir && facing != dir.opposite()) continue;
            var behind = world.getBlockEntityAtIfLoaded(pumpPos.relative(dir), false);
            var pool = behind == null || behind.controller == null ? null : behind.controller.get(ManaPoolController.class, 0);
            if (pool != null) mana = pump.transfer(pool, mana, facing == dir);
        }
        return mana;
    }

    private int transfer(ManaPoolController pool, int mana, boolean toCart) {
        boolean powered = ManaPumpBehavior.powered(block());
        var result = ManaPumpTransfer.calculate(toCart, powered, mana, pool.mana(), !toCart && pool.room() == 0);
        if (result.poolDelta() < 0) pool.extract(-result.poolDelta());
        if (result.poolDelta() > 0) pool.insert(result.poolDelta());
        // 同一刻有多辆车时，任意一次输送成功都保持活动，最后一辆有效车决定读数。
        hasCart |= result.poolDelta() != 0;
        hasCartOnTop = true;
        comparator = result.comparator();
        setState(powered, !powered && (hasCart || active()));
        return result.cartMana();
    }

    private boolean active() {
        var state = blockEntity().blockState();
        return state.get(state.<Boolean>getProperty("active"));
    }

    void refreshPower() {
        boolean powered = ManaPumpBehavior.powered(block());
        setState(powered, !powered && active());
    }

    private void setState(boolean powered, boolean active) {
        var entity = blockEntity();
        var state = entity.blockState();
        var power = state.<Boolean>getProperty("powered");
        var running = state.<Boolean>getProperty("active");
        if (state.get(power) == powered && state.get(running) == active) return;
        var next = ImmutableBlockState.with(ImmutableBlockState.with(state, power, powered), running, active);
        if (entity.world == null || entity.world.getBlockEntityAtIfLoaded(entity.pos, false) != entity) return;
        // 与精灵门核心一样，更新载体和存储层，但不让换状态拆掉原控制器。
        var world = entity.world.world();
        var pos = entity.pos;
        var live = world.getBlockState(pos.x(), pos.y(), pos.z());
        if (!live.ownerId().equals(next.customBlockState().ownerId())) return;
        if (live.registryId() != next.customBlockState().registryId()) {
            world.setBlockState(pos.x(), pos.y(), pos.z(), next.customBlockState(),
                    UpdateFlags.UPDATE_CLIENTS | UpdateFlags.UPDATE_SKIP_ALL_SIDEEFFECTS);
        }
        entity.world.setBlockStateAtIfLoaded(pos, next);
        entity.setBlockState(next);
    }

    @Override public void serverTick() {
        var entity = blockEntity();
        if (entity == null || entity.world == null || entity.world.getBlockEntityAtIfLoaded(entity.pos, false) != entity) return;
        var block = block();
        if (block == null) return;
        boolean active = active();
        animate(block, active);
        if (!hasCartOnTop) comparator = 0;
        boolean powered = ManaPumpBehavior.powered(block);
        setState(powered, active && hasCart && !powered);
        if (powered && block.getWorld().getGameTime() % 8 == 0) {
            block.getWorld().spawnParticle(Particle.DUST, block.getLocation().add(.5, .25, .5),
                    1, .12, .12, .12, 0, new Particle.DustOptions(Color.RED, .6f));
        }
        hasCart = hasCartOnTop = false;
        if (comparator != lastComparator) {
            lastComparator = comparator;
            updateComparators();
        }
    }

    private void animate(Block block, boolean active) {
        float previous = innerRingPos;
        if (innerRingPos < 8 && active && moving >= 0) {
            moving = .8f;
            innerRingPos = Math.min(8, innerRingPos + moving);
            if (innerRingPos == 8) {
                moving = 0;
                block.getWorld().spawnParticle(Particle.SMOKE, block.getLocation().toCenterLocation(), 2, .2, .2, .2, 0);
            }
        } else if (innerRingPos > 0) {
            moving = -1.6f;
            innerRingPos = Math.max(0, innerRingPos + moving);
            if (innerRingPos == 0) moving = 0;
        }
        var dir = facing();
        if (head == null || !head.isValid()) {
            if (CraftEngineItems.byId(HEAD) == null) return;
            head = display(0, block, HEAD, false);
        } else if (headFacing == dir && previous == innerRingPos) return;
        headFacing = dir;
        float offset = -innerRingPos / 14;
        float angle = (float) Math.atan2(dir.stepX(), dir.stepZ());
        pose(head, new Vector3f(dir.stepX() * offset, 0, dir.stepZ() * offset),
                new Quaternionf().rotationY(angle), new Vector3f(1), 1);
    }
}
