package net.bailanya.cebotania.block.lens;

import org.bukkit.DyeColor;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/** 上游三个物品组件在原版服务端的等价存储。只解一层附镜，来源物品始终为独立副本。 */
public final class LensStack {
    public static final NamespacedKey ATTACHED = new NamespacedKey("botania", "attached_lens");
    public static final NamespacedKey TINT = new NamespacedKey("botania", "lens_tint");
    public static final NamespacedKey RAINBOW = new NamespacedKey("botania", "lens_rainbow_tint");
    public static final LensStack EMPTY = new LensStack(null, List.of());
    private final ItemStack source;
    private final List<Part> parts;

    private LensStack(ItemStack source, List<Part> parts) {
        this.source = source;
        this.parts = parts;
    }

    public ItemStack source() { return source == null ? ItemStack.empty() : source.clone(); }
    public List<Part> parts() { return parts; }
    public boolean primary(Lens kind) { return !parts.isEmpty() && parts.getFirst().kind == kind; }
    public boolean has(Lens kind) { return primary(kind) || parts.size() == 2 && parts.getLast().kind == kind; }

    public record Part(Lens kind, Integer tint, boolean rainbow) {
        public int color(long time) {
            if (rainbow) return java.awt.Color.HSBtoRGB((time % 180) / 180f, 1, 1) & 0xffffff;
            return tint == null ? 0xffffff : tint;
        }

        public DyeColor dye() {
            if (rainbow) {
                var colors = DyeColor.values();
                return colors[ThreadLocalRandom.current().nextInt(colors.length)];
            }
            return tint == null ? null : DyeColor.getByColor(org.bukkit.Color.fromRGB(tint));
        }
    }

    private static Part part(ItemStack stack, Lens kind) {
        var data = stack.getPersistentDataContainer();
        Integer rgb = data.has(TINT, PersistentDataType.INTEGER) ? data.get(TINT, PersistentDataType.INTEGER) : null;
        if (data.has(TINT, PersistentDataType.STRING)) {
            var name = data.get(TINT, PersistentDataType.STRING);
            if (name != null) for (var dye : DyeColor.values()) {
                if (dye.name().equalsIgnoreCase(name)) rgb = dye.getColor().asRGB();
            }
        }
        return new Part(kind, rgb == null ? null : rgb & 0xffffff, data.has(RAINBOW));
    }

    public static ItemStack attach(ItemStack main, ItemStack extra) {
        var kind = Lens.of(main);
        if (kind == null || !kind.combines(Lens.of(extra)) || extra.getPersistentDataContainer().has(ATTACHED)
                || main.getPersistentDataContainer().has(ATTACHED)) throw new IllegalArgumentException("透镜不能复合");
        var result = main.asOne();
        result.editPersistentDataContainer(data -> data.set(ATTACHED, PersistentDataType.BYTE_ARRAY, extra.asOne().serializeAsBytes()));
        return result;
    }

    public static ItemStack tint(ItemStack stack, DyeColor color) {
        var result = stack.clone();
        result.editPersistentDataContainer(data -> {
            data.remove(RAINBOW);
            data.set(TINT, PersistentDataType.STRING, color.name().toLowerCase(Locale.ROOT));
        });
        return result;
    }

    public static LensStack read(ItemStack stack) {
        var kind = Lens.of(stack);
        if (kind == null) return EMPTY;
        var source = stack.asOne();
        var first = part(source, kind);
        var data = source.getPersistentDataContainer();
        var bytes = data.has(ATTACHED, PersistentDataType.BYTE_ARRAY) ? data.get(ATTACHED, PersistentDataType.BYTE_ARRAY) : null;
        if (bytes != null && bytes.length > 0 && bytes.length <= 65536) {
            try {
                var extra = ItemStack.deserializeBytes(bytes);
                var second = Lens.of(extra);
                if (kind.combines(second) && !extra.getPersistentDataContainer().has(ATTACHED)) {
                    return new LensStack(source, List.of(first, part(extra, second)));
                }
            } catch (RuntimeException ignored) {
                // 损坏的附镜只停用效果；主镜原始数据仍随取出、掉落完整返还。
            }
        }
        return new LensStack(source, List.of(first));
    }
}
