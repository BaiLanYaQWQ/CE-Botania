package net.bailanya.cebotania.block;

/** 一次输送后的车内储量和请求池子收付的数量。池满与否须计入池底的魔力虚空。 */
record ManaPumpTransfer(int cartMana, int poolDelta) {
    private static final int TRANSFER_RATE = 10_000;
    private static final int CAPACITY = (int) ManaPoolController.CAPACITY;

    static ManaPumpTransfer calculate(boolean toCart, boolean powered, int cart, long pool, boolean full) {
        // 上游先确定发送量，再对接收端截顶。余量不足时不能用实际增量反推扣款。
        if (!powered && toCart && cart < CAPACITY) {
            int sent = (int) Math.min(TRANSFER_RATE, pool);
            return new ManaPumpTransfer(Math.min(CAPACITY, cart + sent), -sent);
        }
        if (!powered && !toCart && !full) {
            int sent = Math.min(TRANSFER_RATE, cart);
            return new ManaPumpTransfer(cart - sent, sent);
        }
        return new ManaPumpTransfer(cart, 0);
    }

    int comparator() {
        // 泵与池体不同，少量魔力不保底输出一级信号。
        return cartMana * 15 / CAPACITY;
    }
}
