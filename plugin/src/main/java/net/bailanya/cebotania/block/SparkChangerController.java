package net.bailanya.cebotania.block;

import net.bailanya.cebotania.platform.Platform;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 火花工匠台（spark_changer）的方块实体控制器。
 *
 * <p>行为对齐上游 {@code SparkTinkererBlock} / {@code SparkTinkererBlockEntity}：</p>
 * <ul>
 *   <li>台内一格，只收四种火花升级件，最多 1 个（靠右键放入/取出）。</li>
 *   <li>红石由低到高（上升沿）时，在水平相邻四格的火花里随机选一个升级件与台内
 *       不相同的（{@code ItemStack.isSameItemSameComponents} 等价判断）交换；连续高电平
 *       不重复触发；低→高的边沿由方块行为的 {@code neighborChanged} 与每刻轮询共同保证。</li>
 *   <li>比较器输出 = 台内升级件的上游 {@code AUGMENT_ID + 1}（空台 0，即四种升级件分别为 2/3/4/5）。</li>
 *   <li>台内升级件随方块实体存档；方块被拆/被替换时掉落。</li>
 * </ul>
 */
public final class SparkChangerController extends DeviceController {

    /** 存档键：台内升级件（序列化字节）。 */
    private static final String UPGRADE_KEY = "upgrade";
    /** 存档键：没有 powered 状态属性时的红石电平回退。 */
    private static final String POWERED_KEY = "powered";
    /** 方块状态里红石外观属性名。 */
    private static final String POWERED_PROPERTY = "powered";

    /** 水平四方向（dx, dz）。 */
    private static final int[][] HORIZONTAL = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** 台内升级件；null 表示空台。始终只存 1 个。 */
    private ItemStack upgrade;
    /**
     * 当方块状态还没有 powered 属性时的回退记忆。默认 true 对应上游
     * {@code registerDefaultState(...setValue(POWERED, true))}：刚放下时不因已通电而触发交换。
     */
    private boolean fallbackPowered = true;
    /** 正在处理红石边沿：防止写 powered 状态引发的邻居回调重入。 */
    private boolean applyingRedstone;

    public SparkChangerController(BlockEntity entity) {
        super(entity, 0, 0);
    }

    @Override
    protected String rootKey() {
        return "cebotania:spark_changer";
    }

    // —— 对外查询（供方块行为/验收读取） ——

    /** 台内升级件的副本；空台返回 null。 */
    public ItemStack upgrade() {
        return upgrade == null ? null : upgrade.asOne();
    }

    public boolean hasUpgrade() {
        return upgrade != null;
    }

    /** 比较器输出：空台 0；四种升级件为上游 AUGMENT_ID + 1（2..5）。 */
    public int comparatorSignal() {
        return SparkUpgrades.comparatorSignal(upgrade);
    }

    /** 当前记录的红石电平（优先读方块状态 powered，退化到存档字段）。 */
    public boolean powered() {
        Boolean fromState = statePowered();
        return fromState != null ? fromState : fallbackPowered;
    }

    // —— 右键交互 ——

    @Override
    boolean interact(Player player, EquipmentSlot hand, ItemStack held) {
        if (player == null || player.getGameMode() == GameMode.SPECTATOR) {
            return false;
        }
        if (upgrade != null) {
            // 上游：台内有物品时先取出放回玩家（即使手里拿着另一个升级件，也不直接替换）。
            var taken = upgrade;
            upgrade = null;
            giveBack(player, taken);
            changed();
            return true;
        }
        if (!SparkUpgrades.isUpgrade(held)) {
            // 空台 + 空手/非升级件：交还给默认交互（上游 PASS_TO_DEFAULT_BLOCK_INTERACTION）。
            return false;
        }
        // 空台 + 手持升级件：只放入 1 个（held.split(1)），其余留在手里；创造模式不消耗。
        upgrade = held.asOne();
        if (player.getGameMode() != GameMode.CREATIVE) {
            var left = held.subtract();
            player.getInventory().setItem(hand, left == null || left.isEmpty() ? null : left);
        }
        changed();
        return true;
    }

    private void changed() {
        markChanged();
        updateComparators();
    }

    // —— 红石：上升沿交换 ——

    /** 每刻轮询兜底：红石电平变化时同步状态；仅在低→高时交换一次。 */
    @Override
    public void serverTick() {
        var block = block();
        if (block != null) {
            applyRedstone(block);
        }
    }

    /** 方块行为的 neighborChanged 调来的即时路径（与每刻轮询共用同一套状态，不会重复交换）。 */
    void onNeighborChanged() {
        var block = block();
        if (block != null) {
            applyRedstone(block);
        }
    }

    private void applyRedstone(Block block) {
        if (applyingRedstone) {
            return;
        }
        boolean power = hasRedstonePower(block);
        boolean powered = powered();
        if (power == powered) {
            return;
        }
        applyingRedstone = true;
        try {
            setPowered(power);
            if (power) {
                doSwap();
            }
        } finally {
            applyingRedstone = false;
        }
    }

    /** 与上游 getBestNeighborSignal(pos) > 0 对齐的红石输入判定。 */
    static boolean hasRedstonePower(Block block) {
        if (block == null) {
            return false;
        }
        try {
            return block.getBlockPower() > 0 || block.isBlockPowered() || block.isBlockIndirectlyPowered();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 上游 {@code SparkTinkererBlockEntity#doSwap}：在水平相邻四格中随机挑一个
     * 火花升级件与台内不相同的火花，互换两者的升级件；没有合适的则不换。
     * 每次交换物品数量严格守恒（两边各自最多 1 个，空位可与升级件互换）。
     */
    void doSwap() {
        var ceWorld = world();
        var pos = position();
        if (ceWorld == null || pos == null) {
            return;
        }
        World world = Platform.bukkit(ceWorld);
        if (world == null || !world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) {
            return;
        }
        List<ItemDisplay> candidates = new ArrayList<>(HORIZONTAL.length);
        for (int[] d : HORIZONTAL) {
            var spark = SparkNetwork.findAt(world, pos.x() + d[0], pos.y(), pos.z() + d[1]);
            if (spark == null) {
                continue;
            }
            ItemStack sparkUpgrade = SparkUpgrades.get(spark);
            if (!SparkUpgrades.same(sparkUpgrade, upgrade)) {
                candidates.add(spark);
            }
        }
        if (candidates.isEmpty()) {
            return;
        }
        var chosen = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        ItemStack sparkUpgrade = SparkUpgrades.get(chosen);
        SparkUpgrades.set(chosen, upgrade);
        // 台内得到火花原先的升级件（可能是 null：火花原本没有升级件，交换后台变空）
        upgrade = sparkUpgrade;
        changed();
    }

    // —— 方块状态 powered ——

    @SuppressWarnings("unchecked")
    private static Property<Boolean> poweredProperty(ImmutableBlockState state) {
        if (state == null) {
            return null;
        }
        try {
            Property<?> property = state.getProperty(POWERED_PROPERTY);
            return property != null && property.valueClass() == Boolean.class ? (Property<Boolean>) property : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private Boolean statePowered() {
        var entity = blockEntity();
        if (entity == null) {
            return null;
        }
        try {
            Property<Boolean> property = poweredProperty(entity.blockState());
            if (property == null) {
                return null;
            }
            Boolean value = entity.blockState().get(property);
            return value;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void setPowered(boolean value) {
        var entity = blockEntity();
        if (entity == null) {
            fallbackPowered = value;
            return;
        }
        boolean wroteState = false;
        try {
            Property<Boolean> property = poweredProperty(entity.blockState());
            if (property != null && entity.world != null && entity.pos != null) {
                var state = entity.blockState();
                Boolean current = state.get(property);
                if (Boolean.valueOf(value).equals(current)) {
                    wroteState = true;
                } else {
                    ImmutableBlockState next = ImmutableBlockState.with(state, property, value);
                    var pos = entity.pos;
                    var ceLevel = entity.world.world();
                    var live = ceLevel.getBlockState(pos.x(), pos.y(), pos.z());
                    if (live.ownerId().equals(next.customBlockState().ownerId())) {
                        if (live.registryId() != next.customBlockState().registryId()) {
                            // 同步服务器原版区块状态与客户端，同时保留 CE 方块实体和控制器。
                            ceLevel.setBlockState(pos.x(), pos.y(), pos.z(), next.customBlockState(),
                                    UpdateFlags.UPDATE_CLIENTS | UpdateFlags.UPDATE_SKIP_ALL_SIDEEFFECTS);
                        }
                        entity.world.setBlockStateAtIfLoaded(pos, next);
                        entity.setBlockState(next);
                        wroteState = true;
                    }
                }
            }
        } catch (Throwable ignored) {
            // 状态写入失败时退回字段记录，不影响交换逻辑
        }
        fallbackPowered = value;
        if (!wroteState) {
            // 没有 powered 属性时把回退电平也存进方块实体，区块重载后仍保持边沿记忆。
            markChanged();
        }
    }

    // —— 存档与拆除掉落 ——

    @Override
    protected void saveExtra(CompoundTag tag) {
        if (upgrade != null) {
            try {
                tag.putByteArray(UPGRADE_KEY, upgrade.asOne().serializeAsBytes());
            } catch (Throwable ignored) {
                // 序列化失败不写
            }
        }
        tag.putBoolean(POWERED_KEY, powered());
    }

    @Override
    protected void loadExtra(CompoundTag tag) {
        upgrade = null;
        var stored = tag.getByteArray(UPGRADE_KEY);
        if (stored != null && stored.length > 0) {
            try {
                var stack = ItemStack.deserializeBytes(stored);
                if (SparkUpgrades.isUpgrade(stack)) {
                    upgrade = stack.asOne();
                }
            } catch (Throwable ignored) {
                // 坏数据直接丢弃，不刷物品
            }
        }
        fallbackPowered = tag.getBoolean(POWERED_KEY, true);
    }

    @Override
    public void onRemove() {
        // 方块被拆/被替换：把台内升级件掉出来，避免丢物。
        var dropped = upgrade;
        upgrade = null;
        if (dropped != null) {
            try {
                World world = Platform.bukkit(world());
                var pos = position();
                if (world != null && pos != null) {
                    world.dropItemNaturally(
                            new Location(world, pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5), dropped.asOne());
                }
            } catch (Throwable ignored) {
                // 掉落失败不能阻止控制器注销
            }
        }
        super.onRemove();
    }
}
