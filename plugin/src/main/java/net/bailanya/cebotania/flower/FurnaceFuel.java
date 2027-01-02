package net.bailanya.cebotania.flower;

import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.Set;

/** 读取原版熔炉燃料时长、容器余物和灰化土/菌丝土等拾取延迟。 */
public final class FurnaceFuel {
    private static final Set<String> IGNORED_BY_ENDOFLAME = Set.of(
            "botania:mana_spreader", "botania:elven_spreader", "botania:gaia_spreader",
            "botania:redstone_spreader", "botania:exoflame");
    private static Method asNMSCopy;
    private static Method nmsGetComponent;
    private static Object cookingFuelType;
    private static boolean nmsReady;
    private static boolean nmsFailed;

    private FurnaceFuel() {
    }

    private static void initNms() {
        if (nmsReady || nmsFailed) return;
        try {
            Class<?> craft = Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack");
            asNMSCopy = craft.getMethod("asNMSCopy", ItemStack.class);
            Class<?> componentType = Class.forName("net.minecraft.core.component.DataComponentType");
            nmsGetComponent = Class.forName("net.minecraft.world.item.ItemStack")
                    .getMethod("get", componentType);
            cookingFuelType = Class.forName("net.minecraft.core.component.DataComponents")
                    .getField("COOKING_FUEL").get(null);
            nmsReady = true;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            nmsFailed = true;
        }
    }

    /** 原版熔炉燃烧刻数；不属于燃料返回 0。 */
    public static int burnTime(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        initNms();
        if (nmsReady) {
            try {
                Object nms = asNMSCopy.invoke(null, stack);
                Object fuel = nmsGetComponent.invoke(nms, cookingFuelType);
                if (fuel == null) return 0;
                Object burn = fuel.getClass().getMethod("burnTime").invoke(fuel);
                if (burn != null && burn.getClass().getName().endsWith("$Constant")) {
                    return (Integer) burn.getClass().getMethod("value").invoke(burn);
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // 引用型燃料交给 Paper API 解析。
            }
        }
        try {
            return stack.getType().asItemType().getBurnDuration();
        } catch (RuntimeException ignored) {
            return 0;
        }
    }

    /** 有合成余物（如岩浆桶后的空桶）的燃料会被原版熔炉保留，火红莲不消耗它。 */
    public static boolean hasCraftingRemainder(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        initNms();
        if (!nmsReady) return stack.getType() == Material.LAVA_BUCKET || stack.getType() == Material.WATER_BUCKET
                || stack.getType() == Material.MILK_BUCKET || stack.getType() == Material.POWDER_SNOW_BUCKET
                || stack.getType() == Material.MUSHROOM_STEW || stack.getType() == Material.RABBIT_STEW
                || stack.getType() == Material.BEETROOT_SOUP || stack.getType() == Material.SUSPICIOUS_STEW;
        try {
            Object nms = asNMSCopy.invoke(null, stack);
            Object item = nms.getClass().getMethod("getItem").invoke(nms);
            return item.getClass().getMethod("getCraftingRemainder").invoke(item) != null;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return false;
        }
    }

    /** 上游 ignored_by_endoflame：所有魔力发射器和驱火者的物品。 */
    public static boolean isIgnoredByEndoflame(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        String id = BotaniaItems.idOf(stack);
        return id != null && IGNORED_BY_ENDOFLAME.contains(id);
    }

    /** 菌丝土 +10 tick，灰化土 +5 tick，其余无额外延迟。 */
    public static int modulatedDelay(Block flower) {
        Material below = flower.getRelative(BlockFace.DOWN).getType();
        if (below == Material.MYCELIUM) return 10;
        if (below == Material.PODZOL) return 5;
        return 0;
    }
}
