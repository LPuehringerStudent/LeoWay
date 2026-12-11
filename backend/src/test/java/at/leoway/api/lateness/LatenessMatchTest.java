package at.leoway.api.lateness;

import static org.junit.jupiter.api.Assertions.*;

import at.leoway.api.domain.DelayRecord;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class LatenessMatchTest {
    static final String HOME = "60501720";
    static final String SCHOOL = "60500120";

    /** Lesson 08:00 Vienna = 07:00Z; 5 min walk: latest arrival at the school stop 06:55Z. */
    static final Instant LESSON = Instant.parse("2026-12-02T07:00:00Z");

    static DelayRecord row(
            String trip, String stop, String plannedZ, Integer delay, String collectedZ) {
        DelayRecord r = new DelayRecord();
        r.source = "linz-ag";
        r.tripId = trip;
        r.line = "19";
        r.stopId = stop;
        r.plannedAt = Instant.parse("2026-12-02T" + plannedZ + ":00Z");
        r.reportedDelay = delay;
        r.collectedAt = Instant.parse("2026-12-02T" + collectedZ + ":00Z");
        return r;
    }

    @Test
    void lastTripPlannedInTimeAtTheSchoolStopWithItsNewestDelay() {
        var rows =
                List.of(
                        row("early", SCHOOL, "06:35", 0, "06:30"),
                        row("planned", SCHOOL, "06:52", 2, "06:40"),
                        row("planned", SCHOOL, "06:52", 7, "06:50"),
                        row("too-late", SCHOOL, "06:58", 0, "06:50"),
                        row("planned", HOME, "06:40", 6, "06:39"));
        var m = LatenessMatch.match(rows, HOME, SCHOOL, 5, LESSON).orElseThrow();
        assertTrue(m.atSchool());
        assertEquals("planned", m.row().tripId);
        assertEquals(7, m.row().reportedDelay);
    }

    @Test
    void homeStopIsUsedWhenTheSchoolStopIsNotWatched() {
        var rows =
                List.of(
                        row("a", HOME, "06:30", 3, "06:29"),
                        row("b", HOME, "06:45", null, "06:44"));
        var m = LatenessMatch.match(rows, HOME, SCHOOL, 5, LESSON).orElseThrow();
        assertFalse(m.atSchool());
        assertEquals("b", m.row().tripId);
        assertNull(m.row().reportedDelay, "no real-time data stays unknown");
    }

    @Test
    void nothingInTheWindowIsNoMatch() {
        var rows =
                List.of(
                        row("old", SCHOOL, "06:05", 4, "06:00"),
                        row("other", "999", "06:50", 4, "06:49"));
        assertTrue(LatenessMatch.match(rows, HOME, SCHOOL, 5, LESSON).isEmpty());
        assertTrue(LatenessMatch.match(List.of(), HOME, SCHOOL, 5, LESSON).isEmpty());
    }
}
