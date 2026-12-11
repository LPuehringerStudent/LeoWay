package at.leoway.api.motis;

import static org.junit.jupiter.api.Assertions.*;

import at.leoway.api.leaveby.Connection;
import at.leoway.api.leaveby.ConnectionSource;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.leaveby.LeaveByCalculator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class MotisTripsTest {
    final ObjectMapper json = new ObjectMapper();

    @Test
    void mapsTransfersAndKeepsTheA02LeaveByTime() throws Exception {
        var journeys = MotisTrips.parse(json.readTree(FakeMotis.fixture("plan.json")));
        assertEquals(3, journeys.size());
        assertEquals("3 > 11", journeys.get(1).connection().line());
        assertEquals(2, journeys.get(1).rides().size());
        var result =
                assertInstanceOf(
                        LeaveBy.InTime.class,
                        LeaveByCalculator.calculate(
                                Instant.parse("2026-11-19T07:00:00Z"),
                                new LeaveByCalculator.Walks(7, 3, 5),
                                journeys.stream().map(MotisTrips.Journey::connection).toList(),
                                Instant.parse("2026-11-18T19:00:00Z")));
        assertEquals(Instant.parse("2026-11-19T06:17:00Z"), result.leaveAt());
        assertEquals(LeaveBy.Source.TIMETABLE, result.source());
    }

    @Test
    void excludesCancelledAndWalkingOnlyJourneys() throws Exception {
        var body = json.readTree(FakeMotis.fixture("plan.json"));
        ((ObjectNode) body.path("itineraries").get(0).path("legs").get(1)).put("cancelled", true);
        for (var leg : body.path("itineraries").get(1).path("legs")) {
            ((ObjectNode) leg).put("mode", "WALK");
        }
        assertEquals(1, MotisTrips.parse(body).size());
    }

    @Test
    void supportsTrainsAndRegionalBusesWithTheSameConnectionContract() throws Exception {
        var body = json.readTree(FakeMotis.fixture("plan.json"));
        var legs = body.path("itineraries").get(0).path("legs");
        ((ObjectNode) legs.get(0)).put("mode", "REGIONAL_RAIL").put("routeShortName", "REX2");
        ((ObjectNode) legs.get(1)).put("routeShortName", "400");
        assertEquals("REX2 > 400", MotisTrips.parse(body).getFirst().connection().line());
    }

    @Test
    void rejectsBadAnswersInsteadOfInventingTimes() throws Exception {
        assertThrows(IOException.class, () -> MotisTrips.parse(json.readTree("{}")));
        var body = json.readTree(FakeMotis.fixture("plan.json"));
        ((ObjectNode) body.path("itineraries").get(0).path("legs").get(0))
                .remove("scheduledStartTime");
        assertThrows(IOException.class, () -> MotisTrips.parse(body));
    }

    @Test
    void usesOwnServerCachesSchedulesAndDoesNotRateLimitDifferentRoutes() throws Exception {
        try (var fake = new FakeMotis(0)) {
            MotisClient client = new MotisClient();
            client.baseUrl = fake.baseUrl();
            client.json = json;
            MotisStops stops = new MotisStops();
            stops.client = client;
            MotisTrips trips = new MotisTrips();
            trips.client = client;
            trips.stops = stops;
            Instant now = Instant.parse("2026-11-18T19:00:00Z");
            trips.useClock(java.time.Clock.fixed(now, java.time.ZoneOffset.UTC));
            trips.delays =
                    new MotisDelays() {
                        @Override
                        public List<Connection> apply(List<MotisTrips.Journey> journeys) {
                            return journeys.stream().map(MotisTrips.Journey::connection).toList();
                        }
                    };
            Instant by = Instant.parse("2026-11-19T06:57:00Z");
            String from = "linzag-2026_at:44:41084:0:1";
            String to = "linzag-2026_at:44:41086:0:1";
            assertEquals(3, trips.arrivingBy(from, to, by).size());
            assertEquals(3, trips.arrivingBy(from, to, by).size());
            java.util.function.Supplier<List<String>> plans =
                    () -> fake.queries.stream().filter(q -> q.startsWith("/api/v6/plan")).toList();
            assertEquals(1, plans.get().size());
            assertEquals(3, trips.arrivingBy("at:44:41085:0:1", to, by).size());
            assertEquals(2, plans.get().size());
            assertTrue(plans.get().getFirst().contains("arriveBy=true"));
            assertTrue(plans.get().getFirst().contains("fromPlace=linzag-2026_at%3A44"));
            fake.status = 503;
            assertThrows(
                    ConnectionSource.Unavailable.class,
                    () -> trips.arrivingBy(from, to, by.plusSeconds(60)));
            trips.useClock(java.time.Clock.fixed(now.plusSeconds(121), java.time.ZoneOffset.UTC));
            assertEquals(
                    3,
                    trips.arrivingBy(from, to, by).size(),
                    "recent timetable survives a short outage");
            trips.useClock(java.time.Clock.fixed(now.plusSeconds(421), java.time.ZoneOffset.UTC));
            assertThrows(ConnectionSource.Unavailable.class, () -> trips.arrivingBy(from, to, by));
        }
    }
}
