package at.leoway.api.motis;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.junit.jupiter.api.Test;

class MotisStopsTest {
    @Test
    void searchesStopsOnlyCachesNamesAndResolvesExactIds() throws Exception {
        try (var fake = new FakeMotis(0)) {
            MotisClient client = new MotisClient();
            client.baseUrl = fake.baseUrl();
            client.json = new ObjectMapper();
            MotisStops stops = new MotisStops();
            stops.client = client;
            var found = stops.search("Meixnerkr");
            assertEquals(1, found.size());
            assertEquals("at:44:41086:0:1", found.getFirst().id(), "no dataset year in saved ids");
            assertEquals(48.262799, found.getFirst().latitude());
            stops.search("meixnerkr");
            assertEquals(1, fake.queries.size());
            assertTrue(fake.queries.getFirst().contains("type=STOP"));
            assertEquals(
                    found.getFirst().id(), stops.search(found.getFirst().id()).getFirst().id());
            assertTrue(fake.queries.getLast().startsWith("/api/v6/stop?"));
            stops.search("linzag-2026_at:44:41086:0:1");
            fake.broken = true;
            assertThrows(IOException.class, () -> stops.search("Different query"));
        }
    }

    @Test
    void unknownYearsAnswer400AndAreSkipped() throws Exception {
        try (var fake = new FakeMotis(0)) {
            MotisClient client = new MotisClient();
            client.baseUrl = fake.baseUrl();
            client.json = new ObjectMapper();
            MotisStops stops = new MotisStops();
            stops.client = client;
            fake.loaded = java.util.Set.of("ooe-2027");
            assertEquals(
                    java.util.List.of("ooe-2027_at:44:41086:0:1"),
                    stops.natives("at:44:41086:0:1", java.time.LocalDate.of(2026, 12, 20)));
            int asked = fake.queries.size();
            stops.natives("at:44:41086:0:1", java.time.LocalDate.of(2026, 12, 20));
            assertEquals(asked, fake.queries.size(), "known and unknown ids are cached");
        }
    }

    @Test
    void timetableYearChangesOnTheSecondSundayOfDecember() {
        assertEquals(
                java.util.List.of(2026, 2027), StopIds.years(java.time.LocalDate.of(2026, 12, 12)));
        assertEquals(
                java.util.List.of(2027, 2026), StopIds.years(java.time.LocalDate.of(2026, 12, 13)));
        assertEquals(
                java.util.List.of(2027, 2028), StopIds.years(java.time.LocalDate.of(2027, 1, 5)));
        assertEquals("Pat:44:41164", StopIds.canonical("ooe-2026_Pat:44:41164"));
        assertEquals("60500120", StopIds.canonical("60500120"));
        assertTrue(StopIds.canonicalId("Pat:44:41164"));
        assertFalse(StopIds.canonicalId("60500120"));
    }

    @Test
    void datasetPrefixesDoNotChangeTheGlobalStationIdentity() {
        assertEquals("at:44:41086", StopIds.station("linzag-2026_at:44:41086:0:1"));
        assertEquals("at:44:41086", StopIds.station("rail-2027_at:44:41086:0:2"));
        assertEquals("60500120", StopIds.global("60500120"));
    }
}
