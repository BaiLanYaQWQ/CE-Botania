package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.data.Levelled;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockSpreadEvent;

/** 闪光不储存魔力，也不掉落方块物品。水源由方块状态保存。 */
public final class ManaFlameController extends DeviceController {
    private static final Key KEY = Key.of("botania:mana_flame");
    private static final int DEFAULT_COLOR = 0x20ff20;
    private int color = DEFAULT_COLOR;

    public ManaFlameController(BlockEntity entity) { super(entity, 0, 0); }
    @Override protected String rootKey() { return "cebotania:mana_flame"; }
    public int color() { return color; }
    public void setColor(int rgb) {
        color = rgb & 0xffffff;
        markChanged();
    }

    @Override protected void saveExtra(CompoundTag tag) { tag.putInt("color", color); }
    @Override protected void loadExtra(CompoundTag tag) { color = tag.getInt("color", DEFAULT_COLOR) & 0xffffff; }

    @Override public void serverTick() {
        var block = block();
        if (block == null || block.getWorld().getGameTime() % 2 != 0) return;
        block.getWorld().spawnParticle(Particle.DUST, block.getLocation().add(.5, .4, .5), 2,
                .055, .11, .055, 0, new Particle.DustOptions(Color.fromRGB(color), .85f));
    }

    static void place(CEWorld storage, Block hit, Block target, int color) {
        var definition = CraftEngineBlocks.byId(KEY);
        if (definition == null || CraftEngineBlocks.isCustomBlock(target) || !target.isReplaceable()) return;
        var before = target.getBlockData();
        boolean water = before.getMaterial() == Material.WATER && before instanceof Levelled level && level.getLevel() == 0;
        var state = definition.defaultState();
        var property = state.<Boolean>getProperty("waterlogged");
        if (property == null) return;
        state = ImmutableBlockState.with(state, property, water);
        var next = target.getState();
        next.setBlockData(CraftEngineBlocks.getBukkitBlockData(state));
        if (!new BlockSpreadEvent(target, hit, next).callEvent() || !target.getBlockData().equals(before)
                || !CraftEngineBlocks.place(target.getLocation(), state, false)) return;
        var pos = new BlockPos(target.getX(), target.getY(), target.getZ());
        var entity = storage.getBlockEntityAtIfLoaded(pos);
        var flame = entity == null ? null : entity.controller.get(ManaFlameController.class, 0);
        if (flame != null) flame.setColor(color);
        else if (CraftEngineBlocks.getCustomBlockState(target) == state && CraftEngineBlocks.remove(target, false)) {
            target.setBlockData(before);
        }
    }

    void extinguish() {
        var block = block();
        var state = blockEntity().blockState();
        var wet = state.<Boolean>getProperty("waterlogged");
        boolean water = wet != null && state.get(wet);
        var next = block.getState();
        next.setType(water ? Material.WATER : Material.AIR);
        if (new BlockFadeEvent(block, next).callEvent() && world().getBlockEntityAtIfLoaded(position()) == blockEntity()
                && CraftEngineBlocks.remove(block, false) && water && block.isEmpty()) block.setType(Material.WATER);
    }
}
