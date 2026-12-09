package at.leoway.api.appeal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AppealRuleTest {
    @Test
    void cancelledTripIsAppealable() {
        assertTrue(AppealRule.appealable(true, true, null, 40));
    }

    @Test
    void lateWithinTheDelayPlus15MinutesIsAppealable() {
        assertTrue(AppealRule.appealable(true, false, 11, 13));
        assertTrue(AppealRule.appealable(true, false, 11, 26));
    }

    @Test
    void lateMoreThanDelayPlus15MinutesIsNot() {
        assertFalse(AppealRule.appealable(true, false, 11, 27));
    }

    @Test
    void onTimeTripIsNot() {
        assertFalse(AppealRule.appealable(true, false, 0, 5));
        assertFalse(AppealRule.appealable(true, false, -2, 5));
    }

    @Test
    void noLiveDataIsNot() {
        assertFalse(AppealRule.appealable(true, false, null, 5));
    }

    @Test
    void noMatchIsNotEvenIfCancelled() {
        assertFalse(AppealRule.appealable(false, false, 11, 13));
        assertFalse(AppealRule.appealable(false, true, null, 13));
    }
}
