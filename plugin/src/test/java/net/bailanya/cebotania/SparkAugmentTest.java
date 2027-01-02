package net.bailanya.cebotania;

import net.bailanya.cebotania.block.SparkUpgrades;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 火花升级件映射与比较器输出的纯逻辑测试（不需要服务器）。
 *
 * <p>期望值来自上游 Botania 1.21.1：{@code BotaniaItems} 中四个升级件的
 * {@code AUGMENT_ID} 依次为 dispersive=1、dominant=2、recessive=3、isolated=4；
 * 上游火花台比较器输出 {@code AUGMENT_ID + 1}，即 2/3/4/5，空台为 0。</p>
 */
final class SparkAugmentTest {

    @Test
    void augmentIdsFollowUpstreamComponentValues() {
        assertEquals(1, SparkUpgrades.augmentId("botania:spark_upgrade_dispersive"));
        assertEquals(2, SparkUpgrades.augmentId("botania:spark_upgrade_dominant"));
        assertEquals(3, SparkUpgrades.augmentId("botania:spark_upgrade_recessive"));
        assertEquals(4, SparkUpgrades.augmentId("botania:spark_upgrade_isolated"));
    }

    @Test
    void comparatorSignalIsAugmentIdPlusOne() {
        assertEquals(0, SparkUpgrades.comparatorSignalFor(null));
        assertEquals(0, SparkUpgrades.comparatorSignalFor(""));
        assertEquals(0, SparkUpgrades.comparatorSignalFor("botania:spark"));
        assertEquals(0, SparkUpgrades.comparatorSignalFor("minecraft:stone"));
        assertEquals(2, SparkUpgrades.comparatorSignalFor("botania:spark_upgrade_dispersive"));
        assertEquals(3, SparkUpgrades.comparatorSignalFor("botania:spark_upgrade_dominant"));
        assertEquals(4, SparkUpgrades.comparatorSignalFor("botania:spark_upgrade_recessive"));
        assertEquals(5, SparkUpgrades.comparatorSignalFor("botania:spark_upgrade_isolated"));
    }

    @Test
    void nonUpgradeItemsMapToZero() {
        assertEquals(0, SparkUpgrades.augmentId("botania:spark"));
        assertEquals(0, SparkUpgrades.augmentId("minecraft:paper"));
        assertEquals(0, SparkUpgrades.augmentId(null));
    }
}
