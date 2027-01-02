package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

/**
 * 火花工匠台方块（botania:spark_changer）的方块行为：
 * 右键存取升级件、比较器输出、红石邻居变化通知。
 *
 * <p>CE 状态要求：属性 {@code waterlogged}（boolean，默认 false）与 {@code powered}
 * （boolean，默认 true，对应上游红石状态）；行为 type = {@code botania:spark_changer}。</p>
 */
public final class SparkChangerBehavior extends WaterloggedBlockBehavior implements EntityBlock {

    public static final Key KEY = Key.of("botania", "spark_changer");

    /** 供主代理在 CeBotaniaPlugin 里调用：BlockBehaviors.register 必须在 CE 载包之前。 */
    public static void register() {
        BlockBehaviors.register(KEY, (block, section) -> new SparkChangerBehavior(block,
                BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class)));
    }

    private int index;

    private SparkChangerBehavior(BlockDefinition block, Property<Boolean> waterlogged) {
        super(block, waterlogged);
    }

    @Override
    public void initControllerId(int id) {
        this.index = id;
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new SparkChangerController(entity);
    }

    // —— 右键：存取升级件 ——

    @Override
    public InteractionResult useWithoutItem(UseOnContext ctx, ImmutableBlockState state) {
        return useOnBlock(ctx, state);
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext ctx, ImmutableBlockState state) {
        if (ctx.getPlayer() == null || !(ctx.getPlayer().platformPlayer() instanceof Player player)
                || player.getGameMode() == GameMode.SPECTATOR) {
            return InteractionResult.PASS;
        }
        var changer = controller(ctx.getLevel().storageWorld().getBlockEntityAtIfLoaded(ctx.getClickedPos()));
        if (changer == null) {
            return InteractionResult.PASS;
        }
        var hand = ctx.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        return changer.interact(player, hand, player.getInventory().getItem(hand))
                ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
    }

    private SparkChangerController controller(BlockEntity entity) {
        return entity == null ? null : entity.controller.getAt(SparkChangerController.class, index);
    }

    // —— 比较器 ——

    @Override
    public boolean hasAnalogOutputSignal(Object block, Object[] args) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(Object block, Object[] args) {
        var changer = controllerAt(args[1], args[2]);
        return changer == null ? 0 : changer.comparatorSignal();
    }

    // —— 红石邻居变化：即时触发上升沿（每刻轮询在控制器里兜底） ——

    @Override
    public void neighborChanged(Object block, Object[] args) {
        try {
            var changer = controllerAt(args[1], args[2]);
            if (changer != null) {
                changer.onNeighborChanged();
            }
        } catch (Throwable ignored) {
            // 参数布局差异或方块实体尚未就绪时忽略，控制器 serverTick 会补上边沿判定。
        }
    }

    /** 按 CE 行为约定：args[1] = Level，args[2] = BlockPos。 */
    private SparkChangerController controllerAt(Object level, Object position) {
        try {
            var world = BukkitAdaptor.adapt(LevelProxy.INSTANCE.getWorld(level)).storageWorld();
            if (world == null) {
                return null;
            }
            return controller(world.getBlockEntityAtIfLoaded(LocationUtils.fromBlockPos(position)));
        } catch (Throwable ignored) {
            return null;
        }
    }
}
