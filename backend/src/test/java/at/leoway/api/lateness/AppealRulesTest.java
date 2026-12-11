package at.leoway.api.lateness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.leoway.api.domain.DelayRecord;
import at.leoway.api.lateness.AppealRules.History;
import at.leoway.api.lateness.AppealRules.Kind;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * What a delay appeal can rest on (#136, F07, #10): a delay, a cancellation or the departure's
 * track record.
 */
class AppealRulesTest {
    static final LocalDate FROM = LocalDate.of(2026, 10, 3);
    static final LocalDate TO = LocalDate.of(2026, 12, 1);

    static DelayRecord row(Integer delay, String status) {
        DelayRecord r = new DelayRecord();
        r.reportedDelay = delay;
        r.tripStatus = status;
        return r;
    }

    static Optional<Kind> kind(int minutesLate, DelayRecord row, History history) {
        return AppealRules.evidence(minutesLate, row, () -> Optional.ofNullable(history))
                .map(AppealRules.Evidence::kind);
    }

    static History history(long measured, long late, Double p90) {
        return new History(FROM, TO, measured, late, 3, p90);
    }

    @Test
    void delayThatExplainsTheLatenessWithinTheWindow() {
        assertEquals(Optional.of(Kind.DELAY), kind(13, row(11, null), null));
        assertEquals(Optional.of(Kind.DELAY), kind(3, row(11, null), null));
        assertEquals(Optional.of(Kind.DELAY), kind(26, row(11, null), null));
        assertEquals(Optional.of(Kind.DELAY), kind(18, row(3, "MONITORED"), null));
    }

    @Test
    void latenessBeyondTheWindowIsNotExplained() {
        assertTrue(kind(27, row(11, null), null).isEmpty());
    }

    @Test
    void delaysUnderThreeMinutesAreNoProof() {
        assertTrue(kind(16, row(1, null), null).isEmpty());
        assertTrue(kind(5, row(2, null), null).isEmpty());
        assertTrue(kind(5, row(0, null), null).isEmpty());
        assertTrue(kind(5, row(-1, null), null).isEmpty());
        assertTrue(kind(5, row(null, null), null).isEmpty());
        assertTrue(kind(0, row(5, null), null).isEmpty());
    }

    @Test
    void cancelledTripsAreProofWhateverTheDelay() {
        assertEquals(Optional.of(Kind.CANCELLED), kind(40, row(null, "CANCELLED"), null));
        assertEquals(Optional.of(Kind.CANCELLED), kind(5, row(12, "EXTRA_TRIP|CANCELLED"), null));
    }

    @Test
    void aDepartureThatIsOftenLateIsProof() {
        // 3 of 10 late is HIGH risk; 90 % of runs were at most 8 min late, so up to 23 min late is
        // explained.
        assertEquals(Optional.of(Kind.TRACK_RECORD), kind(23, row(1, null), history(10, 3, 7.2)));
        assertEquals(
                Optional.of(Kind.TRACK_RECORD), kind(20, row(null, null), history(20, 10, 8.0)));
        assertTrue(kind(24, row(1, null), history(10, 3, 7.2)).isEmpty());
        // MEDIUM risk, too few runs or nothing measured: no proof.
        assertTrue(kind(10, row(1, null), history(10, 2, 7.2)).isEmpty());
        assertTrue(kind(10, row(1, null), history(9, 9, 7.2)).isEmpty());
        assertTrue(kind(10, row(1, null), history(10, 3, null)).isEmpty());
    }

    @Test
    void historyIsOnlyReadWhenNothingStrongerFits() {
        AppealRules.evidence(
                13,
                row(11, null),
                () -> {
                    throw new AssertionError("history read although the delay is enough");
                });
    }

    @Test
    void latePercentRoundsAndSurvivesNoRuns() {
        assertEquals(50, AppealRules.latePercent(7, 14));
        assertEquals(33, AppealRules.latePercent(1, 3));
        assertEquals(0, AppealRules.latePercent(0, 0));
    }
}
