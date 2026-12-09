package at.leoway.api.lateness;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.leoway.api.domain.DelayRecord;
import org.junit.jupiter.api.Test;

/** When a recorded delay supports an appeal (#136, F07: window 15 minutes). */
class AppealRulesTest {
    static DelayRecord delayed(Integer minutes) {
        DelayRecord r = new DelayRecord();
        r.reportedDelay = minutes;
        return r;
    }

    @Test
    void delayThatExplainsTheLatenessWithinTheWindow() {
        assertTrue(AppealRules.appealable(13, delayed(11)));
        assertTrue(AppealRules.appealable(3, delayed(11)));
        assertTrue(AppealRules.appealable(26, delayed(11)));
    }

    @Test
    void latenessBeyondTheWindowIsNotExplained() {
        assertFalse(AppealRules.appealable(27, delayed(11)));
    }

    @Test
    void noDelayNoAppeal() {
        assertFalse(AppealRules.appealable(5, delayed(0)));
        assertFalse(AppealRules.appealable(5, delayed(-1)));
        assertFalse(AppealRules.appealable(5, delayed(null)));
        assertFalse(AppealRules.appealable(0, delayed(5)));
    }
}
