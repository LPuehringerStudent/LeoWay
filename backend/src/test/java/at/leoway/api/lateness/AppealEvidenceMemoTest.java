package at.leoway.api.lateness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** One lateness list runs the 60-day statistics query once per departure, not once per entry. */
class AppealEvidenceMemoTest {
    private static AppealRules.History history() {
        return new AppealRules.History(
                LocalDate.of(2026, 10, 3), LocalDate.of(2026, 12, 1), 14, 7, 3, 5.0);
    }

    @Test
    void loadsOncePerKey() {
        var memo = new AppealEvidence.Memo();
        List<Object> a = List.of("19", "60500120", "07:52");
        List<Object> b = List.of("19", "60500120", "07:58");
        var first = memo.get(a, k -> history());
        assertSame(first, memo.get(a, k -> history()));
        assertEquals(1, memo.loads());
        memo.get(b, k -> history());
        assertEquals(2, memo.loads());
    }
}
