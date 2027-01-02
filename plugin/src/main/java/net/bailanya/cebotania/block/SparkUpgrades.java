package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.BotaniaItems;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.Map;

/**
 * 火花升级件（spark augment）的读写工具。
 *
 * <p>四种升级件与上游 Botania 1.21.1 的 {@code BotaniaDataComponents.AUGMENT_ID}
 * 对应关系（见上游 {@code BotaniaItems} 第 791-808 行）：</p>
 * <ul>
 *   <li>{@code botania:spark_upgrade_dispersive} → 1</li>
 *   <li>{@code botania:spark_upgrade_dominant} → 2</li>
 *   <li>{@code botania:spark_upgrade_recessive} → 3</li>
 *   <li>{@code botania:spark_upgrade_isolated} → 4</li>
 * </ul>
 *
 * <p>上游火花台的比较器输出是 {@code AUGMENT_ID + 1}，所以空台是 0、四种升级件
 * 分别是 2 / 3 / 4 / 5（不是 1-4）。</p>
 *
 * <p>存储分两层：</p>
 * <ol>
 *   <li>火花实体（{@link ItemDisplay}）的 PDC：{@code cebotania:spark_upgrade}，
 *       随实体保存，正常卸载/重载区块时保留。</li>
 *   <li>世界 PDC 的坐标备份：{@code cebotania:spark_upgrade_<x>_<y>_<z>}。简化版火花
 *       挂在魔力池上时，魔力池方块实体在区块卸载时会把火花实体删掉、加载时重建，
 *       新实体的 PDC 是空的；读取升级件时若实体上没有，就从这里恢复并写回实体。</li>
 * </ol>
 *
 * <p>本类不修改 SparkNetwork 的搬运与宿主判定逻辑。</p>
 */
public final class SparkUpgrades {

    public static final String DISPERSIVE = "botania:spark_upgrade_dispersive";
    public static final String DOMINANT = "botania:spark_upgrade_dominant";
    public static final String RECESSIVE = "botania:spark_upgrade_recessive";
    public static final String ISOLATED = "botania:spark_upgrade_isolated";

    /** 物品 id → 上游 AUGMENT_ID 字节值。 */
    private static final Map<String, Integer> AUGMENT_IDS = Map.of(
            DISPERSIVE, 1,
            DOMINANT, 2,
            RECESSIVE, 3,
            ISOLATED, 4);

    private static final String NAMESPACE = "cebotania";
    /** 火花实体 PDC：升级件的序列化字节。 */
    private static final NamespacedKey ENTITY_KEY = new NamespacedKey(NAMESPACE, "spark_upgrade");
    /** 与 SparkNetwork 写入的宿主坐标 key 同名，用来算世界备份的位置。 */
    private static final NamespacedKey POS_KEY = new NamespacedKey(NAMESPACE, "spark_pos");
    private static final String BACKUP_PREFIX = "spark_upgrade_";

    private SparkUpgrades() {
    }

    // —— 映射与比较（纯函数，单元测试直接覆盖） ——

    /** 物品 id 对应的上游 AUGMENT_ID；空/非升级件返回 0。 */
    public static int augmentId(String itemId) {
        Integer id = itemId == null ? null : AUGMENT_IDS.get(itemId);
        return id == null ? 0 : id;
    }

    /** 上游火花台比较器输出：空/非升级件 0，升级件为 AUGMENT_ID + 1（2..5）。 */
    public static int comparatorSignalFor(String itemId) {
        int id = augmentId(itemId);
        return id == 0 ? 0 : id + 1;
    }

    /** 是否为四种火花升级件之一。 */
    public static boolean isUpgrade(ItemStack stack) {
        return stack != null && !stack.isEmpty() && augmentId(BotaniaItems.idOf(stack)) > 0;
    }

    /** 台内物品的比较器输出：空台 0，升级件按 AUGMENT_ID + 1（2..5）。 */
    public static int comparatorSignal(ItemStack stack) {
        if (!isUpgrade(stack)) {
            return 0;
        }
        return comparatorSignalFor(BotaniaItems.idOf(stack));
    }

    /**
     * 上游 {@code ItemStack.isSameItemSameComponents} 的等价判断：忽略数量。
     * 空或非升级件一律视作「没有升级」——两个空视为相同（不交换）。
     */
    public static boolean same(ItemStack a, ItemStack b) {
        boolean emptyA = !isUpgrade(a);
        boolean emptyB = !isUpgrade(b);
        if (emptyA || emptyB) {
            return emptyA && emptyB;
        }
        // Paper 的 ItemStack#isSimilar 在 1.20.5+ 走 isSameItemSameComponents，比较物品与完整数据组件。
        return a.isSimilar(b);
    }

    // —— 火花实体上的读写 ——

    /**
     * 读取火花上挂的升级件；没有则返回 {@code null}。
     * 实体 PDC 空缺时（宿主卸载后重建了火花实体）会从坐标备份恢复并写回实体。
     */
    public static ItemStack get(ItemDisplay spark) {
        if (spark == null) {
            return null;
        }
        try {
            var pdc = spark.getPersistentDataContainer();
            ItemStack direct = decode(pdc.get(ENTITY_KEY, PersistentDataType.BYTE_ARRAY));
            if (direct != null) {
                return direct;
            }
            ItemStack restored = decode(readBackup(spark));
            if (restored != null) {
                pdc.set(ENTITY_KEY, PersistentDataType.BYTE_ARRAY, restored.serializeAsBytes());
            }
            return restored;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 设置火花的升级件（只接受升级件，数量固定为 1）；传 {@code null} 或空/非升级件等价于清除。
     * 同时更新实体 PDC 与世界 PDC 的坐标备份。
     */
    public static void set(ItemDisplay spark, ItemStack upgrade) {
        if (spark == null) {
            return;
        }
        if (!isUpgrade(upgrade)) {
            clear(spark);
            return;
        }
        try {
            var one = upgrade.asOne();
            byte[] bytes = one.serializeAsBytes();
            spark.getPersistentDataContainer().set(ENTITY_KEY, PersistentDataType.BYTE_ARRAY, bytes);
            writeBackup(spark, bytes);
        } catch (Throwable ignored) {
            // 实体已失效等情况：忽略，不中断交换
        }
    }

    /** 清除火花上的升级件（实体 PDC + 坐标备份）。拆除火花前调用。 */
    public static void clear(ItemDisplay spark) {
        if (spark == null) {
            return;
        }
        try {
            spark.getPersistentDataContainer().remove(ENTITY_KEY);
        } catch (Throwable ignored) {
            // 忽略
        }
        clearBackup(spark);
    }

    /**
     * 取出火花上的升级件并清理（实体 PDC 与备份），返回取出的物品；没有则返回 {@code null}。
     * 用于拆除火花时返还物品，保证不增不减。
     */
    public static ItemStack take(ItemDisplay spark) {
        ItemStack upgrade = get(spark);
        clear(spark);
        return upgrade;
    }

    // —— 序列化与坐标备份 ——

    private static ItemStack decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            var stack = ItemStack.deserializeBytes(bytes);
            return isUpgrade(stack) ? stack.asOne() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 由火花实体的宿主坐标（SparkNetwork 的 spark_pos）计算备份 key；缺数据时退回实体所在方块。 */
    private static NamespacedKey backupKey(ItemDisplay spark) {
        String pos = null;
        try {
            pos = spark.getPersistentDataContainer().get(POS_KEY, PersistentDataType.STRING);
        } catch (Throwable ignored) {
            // 忽略
        }
        if (pos == null || pos.isEmpty()) {
            Location loc = spark.getLocation();
            pos = (int) Math.floor(loc.getX()) + "_" + (int) Math.floor(loc.getY()) + "_"
                    + (int) Math.floor(loc.getZ());
        } else {
            pos = pos.replace(',', '_');
        }
        return new NamespacedKey(NAMESPACE, BACKUP_PREFIX + pos);
    }

    private static byte[] readBackup(ItemDisplay spark) {
        try {
            World world = spark.getWorld();
            return world == null ? null
                    : world.getPersistentDataContainer().get(backupKey(spark), PersistentDataType.BYTE_ARRAY);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void writeBackup(ItemDisplay spark, byte[] bytes) {
        try {
            World world = spark.getWorld();
            if (world != null) {
                world.getPersistentDataContainer().set(backupKey(spark), PersistentDataType.BYTE_ARRAY, bytes);
            }
        } catch (Throwable ignored) {
            // 世界不可用时不写备份
        }
    }

    private static void clearBackup(ItemDisplay spark) {
        try {
            World world = spark.getWorld();
            if (world != null) {
                world.getPersistentDataContainer().remove(backupKey(spark));
            }
        } catch (Throwable ignored) {
            // 忽略
        }
    }
}
