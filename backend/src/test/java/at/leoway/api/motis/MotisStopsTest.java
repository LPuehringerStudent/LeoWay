package at.leoway.api.motis;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.junit.jupiter.api.Test;

class MotisStopsTest {
    @Test void searchesStopsOnlyCachesNamesAndResolvesExactIds() throws Exception {
        try (var fake = new FakeMotis(0)) {
            MotisClient client = new MotisClient(); client.baseUrl = fake.baseUrl(); client.json = new ObjectMapper();
            MotisStops stops = new MotisStops(); stops.client = client;
            var found = stops.search("Meixnerkr");
            assertEquals(1, found.size());
            assertEquals("linzag-2026_at:44:41086:0:1", found.getFirst().id());
            assertEquals(48.262799, found.getFirst().latitude());
            stops.search("meixnerkr");
            assertEquals(1, fake.queries.size());
            assertTrue(fake.queries.getFirst().contains("type=STOP"));
            assertEquals(found.getFirst().id(), stops.search(found.getFirst().id()).getFirst().id());
            assertTrue(fake.queries.getLast().startsWith("/api/v6/stop?"));
            fake.broken = true;
            assertThrows(IOException.class, () -> stops.search("Different query"));
        }
    }
    @Test void datasetPrefixesDoNotChangeTheGlobalStationIdentity() {
        assertEquals("at:44:41086", StopIds.station("linzag-2026_at:44:41086:0:1"));
        assertEquals("at:44:41086", StopIds.station("rail-2027_at:44:41086:0:2"));
        assertEquals("60500120", StopIds.global("60500120"));
    }
}
