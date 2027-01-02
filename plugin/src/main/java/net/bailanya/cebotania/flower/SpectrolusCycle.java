package net.bailanya.cebotania.flower;

import net.bailanya.cebotania.platform.BotaniaItems;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Sheep;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** 斑斓花的取食顺序与当前需求色。每朵花独立保存进度。 */
public final class SpectrolusCycle {
    // 上游 ColorHelper.supportedColors() 的顺序与染料编号不同。
    private static final List<DyeColor> SUPPORTED = List.of(
            DyeColor.WHITE, DyeColor.LIGHT_GRAY, DyeColor.GRAY, DyeColor.BLACK,
            DyeColor.BROWN, DyeColor.RED, DyeColor.ORANGE, DyeColor.YELLOW,
            DyeColor.LIME, DyeColor.GREEN, DyeColor.CYAN, DyeColor.LIGHT_BLUE,
            DyeColor.BLUE, DyeColor.PURPLE, DyeColor.MAGENTA, DyeColor.PINK);
    private static final int MAX_COLORS = 128;
    private List<DyeColor> colors;
    private DyeColor next;

    static List<DyeColor> defaultSequence(long seed) {
        var shuffled = new ArrayList<>(SUPPORTED);
        Collections.shuffle(shuffled, new Random(seed));
        return List.copyOf(shuffled);
    }

    public List<DyeColor> sequence(World world) {
        if (colors == null) colors = defaultSequence(world.getSeed());
        if (next == null) next = colors.getFirst();
        return colors;
    }

    /** 首次放置尚未取得世界时仅提供白色回退，查询真实需求色请传入世界。 */
    public DyeColor color() {
        return next == null ? DyeColor.WHITE : next;
    }

    public DyeColor color(World world) {
        sequence(world);
        return next;
    }

    public void restore(DyeColor next, World world) {
        restore(null, next, world);
    }

    /** 对应上游物品组件 color_sequence 和 next_color，缺省序列由放置世界决定。 */
    public void restore(List<DyeColor> sequence, DyeColor next, World world) {
        colors = sequence == null || sequence.isEmpty() || sequence.size() > MAX_COLORS
                ? defaultSequence(world.getSeed()) : List.copyOf(sequence);
        this.next = next == null ? colors.getFirst() : next;
    }

    // 与上游一致，允许自定义列表含重复色。匹配后从首个同色位置推进。
    int consume(DyeColor offered, int mana) {
        if (offered == null || offered != next) return 0;
        int index = colors.indexOf(next) + 1;
        next = index == colors.size() ? colors.getFirst() : colors.get(index);
        return mana;
    }

    /** 满魔也会取食并推进颜色。调用方负责将返回值按储量上限截断。 */
    public long tick(Block block) {
        var world = block.getWorld();
        sequence(world);
        var center = block.getLocation().toCenterLocation();
        long generated = 0;
        // 先处理碰到花所在方块的羊。上游对错色和已剪毛的羊同样执行死亡处理。
        for (var sheep : world.getNearbyEntitiesByType(Sheep.class, center, .5)) {
            if (!sheep.isValid() || sheep.isDead()) continue;
            if (!sheep.isSheared() && sheep.getColor() == next) {
                boolean adult = sheep.isAdult();
                var wool = Material.valueOf(next.name() + "_WOOL");
                generated += consume(next, adult ? 5000 : 1);
                var at = sheep.getLocation();
                world.playSound(at, Sound.ENTITY_SHEEP_DEATH, SoundCategory.NEUTRAL, .9f, adult ? 1f : 1.5f);
                world.playSound(at, Sound.ENTITY_GENERIC_EAT, SoundCategory.NEUTRAL, 1f, 1f);
                at.add(0, sheep.getEyeHeight(), 0);
                var meat = sheep.getFireTicks() > 0 ? Material.COOKED_MUTTON : Material.MUTTON;
                world.spawnParticle(Particle.ITEM, at, 20, .1, .1, .1, .05, ItemStack.of(meat));
                world.spawnParticle(Particle.ITEM, at, 20, .1, .1, .1, .05, ItemStack.of(wool));
            }
            sheep.setHealth(0);
        }
        // 一个掉落实体只计一次，整叠消耗。原版羊毛载体上的 CE 自定义物品不可吃。
        for (var item : world.getNearbyEntitiesByType(Item.class, center, 1.5)) {
            if (!item.isValid() || item.getTicksLived() <= 0 || !FlowerLogic.available(item, 0)) continue;
            var stack = item.getItemStack();
            var material = stack.getType();
            if (!material.name().endsWith("_WOOL") || !BotaniaItems.idOf(stack).startsWith("minecraft:")) continue;
            var offered = DyeColor.valueOf(material.name().substring(0, material.name().length() - 5));
            if (offered == next) {
                generated += consume(offered, 1200);
                world.spawnParticle(Particle.ITEM, center, 10, .1, .1, .1, .03, stack);
            }
            item.remove();
        }
        return generated;
    }

    public void save(CompoundTag tag) {
        if (colors == null) return;
        byte[] ids = new byte[colors.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = colors.get(i).getWoolData();
        tag.putByteArray("colors", ids);
        tag.putByte("nextColor", next.getWoolData());
    }

    public void load(CompoundTag tag) {
        colors = null;
        next = null;
        byte[] ids = tag.getByteArray("colors", new byte[0]);
        if (ids.length == 0 || ids.length > MAX_COLORS) return;
        var loaded = new ArrayList<DyeColor>(ids.length);
        for (byte id : ids) {
            DyeColor color = DyeColor.getByWoolData(id);
            if (color == null) return;
            loaded.add(color);
        }
        colors = List.copyOf(loaded);
        next = DyeColor.getByWoolData(tag.getByte("nextColor", colors.getFirst().getWoolData()));
        if (next == null) next = colors.getFirst();
    }
}
