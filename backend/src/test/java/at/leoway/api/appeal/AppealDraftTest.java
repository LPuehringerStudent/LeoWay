package at.leoway.api.appeal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.leoway.api.domain.DelayRecord;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AppealDraftTest {
    static DelayRecord row(String stop, Integer delay) {
        DelayRecord r = new DelayRecord();
        r.line = "19";
        r.stopId = stop;
        r.plannedAt = Instant.parse("2026-12-02T06:42:00Z");
        r.reportedDelay = delay;
        return r;
    }

    @Test
    void delayDraft() {
        AppealDraft.Text t = AppealDraft.of(Instant.parse("2026-12-02T07:00:00Z"), 13, row("60500120", 11), false,
                "https://x.test/verify/T", Instant.parse("2027-01-01T10:00:00Z"));
        assertEquals("Delay appeal: late on Wednesday 2 December 2026", t.subject());
        assertEquals("Dear form teacher,\n\nI was marked 13 min late on Wednesday 2 December 2026 (lesson at 08:00). "
                + "My bus line 19 at Meixnerkreuzung was planned for 07:42 and was 11 min late, recorded by LeoWay.\n\n"
                + "You can check the recorded delay here:\nhttps://x.test/verify/T\n"
                + "The link is valid until 1 January 2027.\n\nKind regards", t.body());
    }

    @Test
    void cancelledDraftAndUnknownStopShowTheId() {
        AppealDraft.Text t = AppealDraft.of(Instant.parse("2026-12-02T07:00:00Z"), 13, row("12345", null), true,
                "u", Instant.parse("2027-01-01T10:00:00Z"));
        assertTrue(t.body().contains("at 12345 was planned for 07:42 and was cancelled, recorded by LeoWay."));
    }
}
