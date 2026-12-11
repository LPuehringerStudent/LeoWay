package at.leoway.api.leaveby;

import static org.junit.jupiter.api.Assertions.*;

import at.leoway.api.motis.MotisTrips;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConnectionSourcesTest {
    final Instant now = Instant.parse("2026-11-19T06:00:00Z");

    @Test
    void fallsBackAndRemovesDatasetPrefixesForLinzAg() {
        var sources = new ConnectionSources();
        sources.source = "motis";
        sources.motis =
                new MotisTrips() {
                    @Override
                    public List<Connection> arrivingBy(String from, String to, Instant by) {
                        throw new ConnectionSource.Unavailable("down", null);
                    }
                };
        sources.linz =
                new LinzAgTrips() {
                    @Override
                    public List<Connection> arrivingBy(String from, String to, Instant by) {
                        assertEquals("at:44:41084:0:1", from);
                        assertEquals("60500120", to);
                        return List.of(
                                new Connection(
                                        "19",
                                        "efa",
                                        by.atZone(LeaveBy.VIENNA).toLocalDate(),
                                        by,
                                        by.plusSeconds(60),
                                        null));
                    }

                    @Override
                    public List<Connection> arrivingByInBackground(
                            String from, String to, Instant by) {
                        return arrivingBy(from, to, by);
                    }
                };
        assertEquals(
                "19",
                sources.arrivingBy("linzag-2026_at:44:41084:0:1", "60500120", now)
                        .getFirst()
                        .line());
        assertEquals(
                1,
                sources.arrivingByInBackground("linzag-2026_at:44:41084:0:1", "60500120", now)
                        .size());
    }

    @Test
    void wayHomeIsDelegatedWithTheSameBackup() {
        var sources = new ConnectionSources();
        sources.source = "motis";
        sources.motis =
                new MotisTrips() {
                    @Override
                    public List<Connection> departingAfter(String from, String to, Instant after) {
                        throw new ConnectionSource.Unavailable("down", null);
                    }
                };
        sources.linz =
                new LinzAgTrips() {
                    @Override
                    public List<Connection> departingAfter(String from, String to, Instant after) {
                        assertEquals("at:44:41086:0:1", from);
                        return List.of(
                                new Connection(
                                        "3",
                                        "efa",
                                        after.atZone(LeaveBy.VIENNA).toLocalDate(),
                                        after,
                                        after.plusSeconds(60),
                                        null));
                    }
                };
        assertEquals(
                "3",
                sources.departingAfter("at:44:41086:0:1", "at:44:41084:0:1", now)
                        .getFirst()
                        .line());
        sources.source = "linz-ag";
        assertEquals(1, sources.departingAfter("linzag-2026_at:44:41086:0:1", "x", now).size());
    }

    @Test
    void validEmptyMotisAnswerDoesNotUseTheBackup() {
        var sources = new ConnectionSources();
        sources.source = "motis";
        sources.motis =
                new MotisTrips() {
                    @Override
                    public List<Connection> arrivingBy(String from, String to, Instant by) {
                        return List.of();
                    }
                };
        assertEquals(List.of(), sources.arrivingBy("a", "b", now));
    }

    @Test
    void rejectsUnknownSourceSetting() {
        var sources = new ConnectionSources();
        sources.source = "typo";
        assertThrows(IllegalArgumentException.class, sources::validate);
    }
}
