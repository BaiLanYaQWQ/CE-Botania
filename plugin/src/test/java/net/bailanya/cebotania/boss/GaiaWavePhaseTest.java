package net.bailanya.cebotania.boss;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GaiaWavePhaseTest {
    @Test
    void startsStrictlyBelowTwentyPercentAndRunsOnce() {
        var phase = new GaiaWavePhase();
        assertFalse(phase.startIfNeeded(0.2));
        assertTrue(phase.waitingForThreshold(0.199));
        assertTrue(phase.startIfNeeded(0.199));

        var waves = new ArrayList<Integer>();
        for (int tick = 0; tick < 900; tick++) {
            assertTrue(phase.invulnerable());
            assertTrue(phase.summoning());
            assertEquals(tick < 20, phase.rising());
            if (phase.waveDue()) waves.add(tick);
            phase.advance();
        }
        assertEquals(List.of(100, 180, 260, 340, 420, 500, 580, 660, 740), waves);
        assertFalse(phase.summoning());
        for (int tick = 0; tick < 20; tick++) {
            assertTrue(phase.invulnerable());
            assertFalse(phase.waveDue());
            phase.advance();
        }
        assertFalse(phase.invulnerable());
        assertFalse(phase.waitingForThreshold(0.01));
        assertFalse(phase.startIfNeeded(0.01));
    }
}
