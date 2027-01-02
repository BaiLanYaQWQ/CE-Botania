package net.bailanya.cebotania.block;

import net.bailanya.cebotania.block.lens.Lens;
import net.bailanya.cebotania.block.lens.LensStack;
import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Color;
import org.bukkit.GameEvent;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** 槽归方块实体所有，悬浮模型和飞行中的来源透镜均不参与库存结算。 */
public final class ManaPrismController extends DeviceController {
    private ItemStack slot;
    private LensStack effect = LensStack.EMPTY;
    private boolean refreshDisplay;

    public ManaPrismController(BlockEntity entity) { super(entity, 0, 1); }
    @Override protected String rootKey() { return "cebotania:prism"; }

    public ItemStack lens() { return slot == null ? ItemStack.empty() : slot.clone(); }

    private void setLens(ItemStack stack) {
        effect = LensStack.read(stack);
        slot = stack;
        refreshDisplay = true;
    }

    @Override boolean interact(Player player, EquipmentSlot hand, ItemStack held) {
        var inventory = player.getInventory();
        boolean insert = Lens.of(held) != null && (slot == null || !held.isSimilar(slot));
        if (!insert && (slot == null || !inventory.getItemInMainHand().isEmpty() && !slot.isSimilar(held))) return false;
        var previous = slot;
        setLens(insert ? held.asOne() : null);
        if (insert) inventory.setItem(hand, held.getAmount() == 1 ? null : held.asQuantity(held.getAmount() - 1));
        markChanged();
        if (previous != null) giveBack(player, previous);
        syncState(powered());
        clearParts();
        var center = block().getLocation().toCenterLocation();
        center.getWorld().playSound(center, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.BLOCKS, 1, insert ? 1.2f : .8f);
        center.getWorld().sendGameEvent(player, GameEvent.BLOCK_CHANGE, center.toVector());
        return true;
    }

    boolean powered() {
        var block = block();
        return block.isBlockPowered() || block.isBlockIndirectlyPowered();
    }

    // 风暴主镜在上游拒绝小行星牵引，因而不能由棱镜赋予；附镜不参与此检查。
    LensStack effect() { return effect.primary(Lens.STORM) ? LensStack.EMPTY : effect; }

    private void syncState(boolean powered) {
        var entity = blockEntity();
        if (entity == null || entity.world == null || entity.world.getBlockEntityAtIfLoaded(entity.pos, false) != entity) return;
        var state = entity.blockState();
        var power = state.<Boolean>getProperty("powered");
        var occupied = state.<Boolean>getProperty("has_lens");
        if (power == null || occupied == null || state.get(power) == powered && state.get(occupied) == (slot != null)) return;
        var next = ImmutableBlockState.with(ImmutableBlockState.with(state, power, powered), occupied, slot != null);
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
        var block = block();
        if (block == null) return;
        boolean powered = powered();
        syncState(powered);
        long tick = block.getWorld().getGameTime();
        if (powered && tick % 6 == 0) block.getWorld().spawnParticle(Particle.DUST, block.getLocation().toCenterLocation(),
                1, .15, .25, .15, 0, new Particle.DustOptions(Color.RED, .6f));
        if (refreshDisplay) {
            clearParts();
            refreshDisplay = false;
        }
        if (slot == null || tick % 2 != 0 || Lens.of(slot) == null) return;
        var display = display(0, block, BotaniaItems.idOf(slot), false);
        if (!display.getItemStack().isSimilar(slot)) display.setItemStack(slot.clone());
        pose(display, new Vector3f(0, (float) Math.sin(tick * .05) * .467f, 0),
                new Quaternionf().rotateX((float) Math.PI / 2), new Vector3f(1.003f, 1.003f, 1), 2);
    }

    @Override protected void saveExtra(CompoundTag tag) {
        if (slot != null) tag.putByteArray("lens", slot.serializeAsBytes());
    }

    @Override protected void loadExtra(CompoundTag tag) {
        var bytes = tag.getByteArray("lens");
        setLens(bytes == null || bytes.length == 0 ? null : ItemStack.deserializeBytes(bytes));
    }

    @Override public void onRemove() {
        var block = block();
        if (block != null && slot != null) {
            var drop = slot;
            setLens(null);
            block.getWorld().dropItemNaturally(block.getLocation().toCenterLocation(), drop);
        }
        super.onRemove();
    }
}
