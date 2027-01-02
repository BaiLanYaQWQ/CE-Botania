package net.bailanya.cebotania.block;

import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static net.bailanya.cebotania.block.ManaEnchanterController.cost;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class ManaEnchanterTest {
    @Test void 单项魔耗和权重上限() {
        assertEquals(24_937, cost(10, 1, 1, false));
        assertEquals(174_562, cost(10, 5, 1, false));
        assertEquals(81_046, cost(2, 1, 1, true));
        assertEquals(0, cost(15, 5, 2, true));
        assertEquals(0, cost(50, 5, 2, true));
    }

    @Test void 先按总项数计算再逐项截断() {
        assertEquals(447_890, cost(10, 5, 3, false) + cost(5, 3, 3, false) + cost(2, 1, 3, true));
        // 换成双精度后会得到 253575，上游用的是单精度。
        assertEquals(253_574, cost(1, 3, 5, false));
        assertEquals(Integer.MAX_VALUE, cost(1, 255, 12, true));
    }

    @Test void 旧存档缺少输入时不接收魔力也不推进() {
        var table = new ManaEnchanterController(null);
        table.loadCustomData(new CompoundTag());
        var tag = new CompoundTag();
        tag.putString("stage", "GATHER_MANA");
        tag.putLong("mana", 123);
        tag.putLong("manaRequired", 400);
        var root = new CompoundTag();
        root.put("cebotania:enchanter", tag);
        table.loadCustomData(root);
        for (int i = 0; i < 10; i++) table.serverTick();
        assertEquals(ManaEnchanterController.Stage.IDLE, table.stage());
        assertEquals(0, table.mana());
        assertEquals(0, table.room());
        assertEquals(0, table.insert(Long.MAX_VALUE));
        assertEquals(0, table.extract(1));
        table.onUnload();
        table.onRemove();
        table.onRemove();
    }
}
