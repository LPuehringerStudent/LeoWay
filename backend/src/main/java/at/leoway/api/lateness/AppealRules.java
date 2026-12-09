package at.leoway.api.lateness;

import at.leoway.api.domain.DelayRecord;

/**
 * When a matched connection supports a delay appeal (#136, F07). Pure logic, so it can be tested without a database.
 *
 * <p>The sync only stores absences that end within the first lesson, so "longer than the first lesson" never reaches
 * this point. What's left is the window: the recorded delay must explain the lateness to within {@link #WINDOW_MINUTES}
 * (spec: "proposed: 15 minutes"). A trip without real-time data, on time or early explains nothing. Cancelled trips
 * are left to a later change once the form teachers say how they want them shown (#10).
 */
public final class AppealRules {
    /** Minutes the student may arrive later than the recorded delay alone would explain. */
    public static final int WINDOW_MINUTES = 15;

    private AppealRules() {}

    public static boolean appealable(int minutesLate, DelayRecord row) {
        if (minutesLate <= 0 || row.reportedDelay == null || row.reportedDelay <= 0) return false;
        return minutesLate <= row.reportedDelay + WINDOW_MINUTES;
    }
}
