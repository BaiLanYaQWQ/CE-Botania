package net.bailanya.cebotania.block;

import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.util.Key;

/**
 * 魔力环绕器方块（botania:tiny_planet_block）的方块行为：
 * 水logged + 方块实体。偏转魔力脉冲的玩法逻辑不在这里，见
 * {@link TinyPlanetBlockController} 与 {@link net.bailanya.cebotania.bauble.TinyPlanet}。
 *
 * <p>CE 状态要求：属性 {@code waterlogged}（boolean，默认 false）；行为 type = {@code botania:tiny_planet_block}。</p>
 */
public final class TinyPlanetBehavior extends WaterloggedBlockBehavior implements EntityBlock {

    public static final Key KEY = Key.of("botania", "tiny_planet_block");

    /** 供主代理在 CeBotaniaPlugin 里调用：BlockBehaviors.register 必须在 CE 载包之前。 */
    public static void register() {
        BlockBehaviors.register(KEY, (block, section) -> new TinyPlanetBehavior(block,
                BlockBehaviorFactory.getProperty(section.path(), block, "waterlogged", Boolean.class)));
    }

    private TinyPlanetBehavior(BlockDefinition block, Property<Boolean> waterlogged) {
        super(block, waterlogged);
    }

    @Override
    public void initControllerId(int id) {
        // 只有一个控制器，不需要记录下标。
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new TinyPlanetBlockController(entity);
    }
}
