package at.leoway.api.stats;

import static org.junit.jupiter.api.Assertions.assertEquals;

import at.leoway.api.stats.DelayRisk.Level;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Thresholds and rounding of the baseline risk (F11, #138). */
class DelayRiskTest {

    @Test
    void fewerThanTenRunsIsNotEnoughHistory() {
        assertEquals(Optional.empty(), DelayRisk.level(0, 0));
        assertEquals(Optional.empty(), DelayRisk.level(9, 9));
        assertEquals(Optional.of(Level.HIGH), DelayRisk.level(10, 3));
    }

    @Test
    void levelsSwitchAtTenAndThirtyPercent() {
        assertEquals(Optional.of(Level.LOW), DelayRisk.level(30, 0));
        assertEquals(Optional.of(Level.LOW), DelayRisk.level(30, 2)); // 6.7 %
        assertEquals(Optional.of(Level.MEDIUM), DelayRisk.level(30, 3)); // exactly 10 %
        assertEquals(Optional.of(Level.MEDIUM), DelayRisk.level(30, 8)); // 26.7 %
        assertEquals(Optional.of(Level.HIGH), DelayRisk.level(30, 9)); // exactly 30 %
        assertEquals(Optional.of(Level.HIGH), DelayRisk.level(30, 30));
        assertEquals(Optional.of(Level.LOW), DelayRisk.level(11, 1)); // 9.1 %
        assertEquals(Optional.of(Level.MEDIUM), DelayRisk.level(12, 3)); // 25 %
    }

    @Test
    void bufferIsThe80thPercentileRoundedUpAndZeroWhenLow() {
        assertEquals(0, DelayRisk.buffer(Level.LOW, 12.0));
        assertEquals(6, DelayRisk.buffer(Level.HIGH, 5.2));
        assertEquals(6, DelayRisk.buffer(Level.MEDIUM, 6.0));
        assertEquals(
                6,
                DelayRisk.buffer(Level.MEDIUM, 6.0000000000001),
                "float noise is not a whole minute");
        assertEquals(0, DelayRisk.buffer(Level.HIGH, -1.5), "early runs suggest nothing");
        assertEquals(0, DelayRisk.buffer(Level.HIGH, null));
        assertEquals(30, DelayRisk.buffer(Level.HIGH, 45.0), "a route stores at most 30 minutes");
    }
}
