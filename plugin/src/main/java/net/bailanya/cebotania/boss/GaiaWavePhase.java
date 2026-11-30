package net.bailanya.cebotania.boss;

/** 一次性的低血量召怪阶段；所有刻数均由主线程推进。 */
final class GaiaWavePhase {
    static final int DURATION = 900;
    static final int RISE_TICKS = 20;
    static final int RECOVERY_TICKS = 20;
    private int elapsed = -1;

    boolean startIfNeeded(double healthFraction) {
        if (elapsed == -1 && healthFraction < 0.2) {
            elapsed = 0;
            return true;
        }
        return false;
    }

    boolean waitingForThreshold(double healthFraction) { return elapsed == -1 && healthFraction < 0.2; }
    boolean summoning() { return elapsed >= 0 && elapsed < DURATION; }
    boolean finishedSummoning() { return elapsed >= DURATION; }
    boolean invulnerable() { return elapsed >= 0 && elapsed < DURATION + RECOVERY_TICKS; }
    boolean rising() { return summoning() && elapsed < RISE_TICKS; }

    boolean waveDue() {
        return summoning() && elapsed > 40 && DURATION - elapsed > 80 && (DURATION - elapsed) % 80 == 0;
    }

    void advance() {
        if (invulnerable()) elapsed++;
    }
}
