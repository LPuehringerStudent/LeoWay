package at.leoway.api.motis;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Polyline decoding, the chosen day and the legs of a recorded plan (#141). */
class MotisShapesTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void decodesGooglesExampleWithPrecisionFive() throws Exception {
        var points =
                MotisShapes.decode(
                        JSON.readTree(
                                "{\"points\":\"_p~iF~ps|U_ulLnnqC_mqNvxq`@\",\"precision\":5}"));
        assertEquals(3, points.size());
        assertArrayEquals(new double[] {38.5, -120.2}, points.get(0), 1e-9);
        assertArrayEquals(new double[] {40.7, -120.95}, points.get(1), 1e-9);
        assertArrayEquals(new double[] {43.252, -126.453}, points.get(2), 1e-9);
    }

    @Test
    void brokenPolylinesAreAnError() {
        assertThrows(
                IOException.class,
                () ->
                        MotisShapes.decode(
                                JSON.readTree("{\"points\":\"_p~iF~ps|\",\"precision\":5}")));
        assertThrows(
                IOException.class,
                () -> MotisShapes.decode(JSON.readTree("{\"points\":\"ab \",\"precision\":6}")));
        assertThrows(
                IOException.class,
                () -> MotisShapes.decode(JSON.readTree("{\"points\":\"??\",\"precision\":12}")));
    }

    @Test
    void usesTheNextWeekdayMorning() {
        // Wednesday 9 December 2026, 07:00 and 08:00 in Vienna
        assertEquals(
                LocalDate.of(2026, 12, 9),
                MotisShapes.schoolDay(Instant.parse("2026-12-09T06:00:00Z")));
        assertEquals(
                LocalDate.of(2026, 12, 10),
                MotisShapes.schoolDay(Instant.parse("2026-12-09T07:00:00Z")));
        // Friday afternoon and Saturday go to Monday
        assertEquals(
                LocalDate.of(2026, 12, 14),
                MotisShapes.schoolDay(Instant.parse("2026-12-11T14:00:00Z")));
        assertEquals(
                LocalDate.of(2026, 12, 14),
                MotisShapes.schoolDay(Instant.parse("2026-12-12T05:00:00Z")));
    }

    @Test
    void recordedPlanGivesRidesAlongTheStreets() throws Exception {
        List<MotisShapes.Leg> legs =
                MotisShapes.parse(
                        JSON.readTree(
                                FakeMotis.fixture(
                                        "recorded/plan-hbf-limesstrasse-arrive-0755.json")),
                        Instant.parse("2026-12-04T06:55:00Z"));
        List<MotisShapes.Leg> rides = legs.stream().filter(l -> !l.walking()).toList();
        assertEquals(List.of("3", "19"), rides.stream().map(MotisShapes.Leg::line).toList());
        assertEquals("Leonding Meixnerkreuzung", rides.getLast().from().name());
        for (MotisShapes.Leg ride : rides) {
            assertFalse(ride.line().isBlank());
            assertTrue(ride.points().size() > 2, "a ride follows the street, not a straight line");
            for (double[] p : ride.points()) {
                assertTrue(
                        p[0] > 48.0 && p[0] < 48.5 && p[1] > 14.0 && p[1] < 14.6,
                        "point near Linz");
            }
        }
        assertTrue(legs.getLast().arrival().isAfter(legs.getFirst().departure()));
    }

    @Test
    void noItinerariesIsEmptyAndGarbageIsAnError() throws Exception {
        assertEquals(
                List.of(), MotisShapes.parse(JSON.readTree("{\"itineraries\":[]}"), Instant.EPOCH));
        assertThrows(
                IOException.class, () -> MotisShapes.parse(JSON.readTree("{}"), Instant.EPOCH));
    }
}
