package net.bailanya.cebotania.block;

import org.junit.jupiter.api.Test;

import static net.bailanya.cebotania.block.ManaPumpTransfer.calculate;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class ManaPumpTransferTest {
    @Test void 双向每刻上限一万且不能透支() {
        assertEquals(new ManaPumpTransfer(10_001, -10_000), calculate(true, false, 1, 20_000, false));
        assertEquals(new ManaPumpTransfer(10_000, 10_000), calculate(false, false, 20_000, 1, false));
        assertEquals(new ManaPumpTransfer(42, -42), calculate(true, false, 0, 42, false));
        assertEquals(new ManaPumpTransfer(0, 42), calculate(false, false, 42, 0, false));
        assertEquals(new ManaPumpTransfer(0, 0), calculate(true, false, 0, 0, false));
        assertEquals(new ManaPumpTransfer(0, 0), calculate(false, false, 0, 0, false));
    }

    @Test void 剩余空间不足时按发送量扣款而完全装满时停机() {
        assertEquals(new ManaPumpTransfer(1_000_000, -10_000), calculate(true, false, 999_999, 15_000, false));
        assertEquals(new ManaPumpTransfer(1_000_000, 0), calculate(true, false, 1_000_000, 15_000, false));
        assertEquals(new ManaPumpTransfer(5_000, 10_000), calculate(false, false, 15_000, 999_999, false));
        assertEquals(new ManaPumpTransfer(15_000, 0), calculate(false, false, 15_000, 1_000_000, true));
    }

    @Test void 满池仍能输出而魔力虚空允许继续输入() {
        assertEquals(new ManaPumpTransfer(10_000, -10_000), calculate(true, false, 0, 1_000_000, true));
        assertEquals(new ManaPumpTransfer(0, 10_000), calculate(false, false, 10_000, 1_000_000, false));
    }

    @Test void 通电双向停机但保留车内读数() {
        for (boolean toCart : new boolean[]{false, true}) {
            var stopped = calculate(toCart, true, 500_000, 500_000, false);
            assertEquals(new ManaPumpTransfer(500_000, 0), stopped);
            assertEquals(7, stopped.comparator());
        }
    }

    @Test void 泵比较器按转移后储量向下取整且不保底() {
        assertEquals(0, calculate(true, false, 56_666, 10_000, false).comparator());
        assertEquals(1, calculate(true, false, 56_667, 10_000, false).comparator());
        assertEquals(14, calculate(false, false, 1_000_000, 0, false).comparator());
        assertEquals(15, calculate(true, false, 999_999, 1, false).comparator());
    }
}
