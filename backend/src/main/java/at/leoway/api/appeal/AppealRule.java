package at.leoway.api.appeal;

/** When a lateness entry can be appealed (#136). Pure logic. */
public final class AppealRule {
    /** How much later than the recorded delay the student may have arrived, e.g. for the walk to class. */
    static final int SLACK_MINUTES = 15;

    private AppealRule() {}

    /**
     * @param matched the entry has a matched connection; without one nothing is guessed
     * @param cancelled the matched trip was cancelled
     * @param delayMinutes last recorded delay; null if there was no real-time data
     * @param minutesLate how late the student was marked
     */
    public static boolean appealable(boolean matched, boolean cancelled, Integer delayMinutes, int minutesLate) {
        if (!matched) return false;
        if (cancelled) return true;
        return delayMinutes != null && delayMinutes > 0 && minutesLate <= delayMinutes + SLACK_MINUTES;
    }
}
