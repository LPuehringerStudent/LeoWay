package at.leoway.api.appeal;

import at.leoway.api.domain.DelayRecord;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.stops.StopNames;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** The email draft of a delay appeal (#136). It has no student name: the student signs it. */
public final class AppealDraft {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE d MMMM uuuu", Locale.ENGLISH);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);

    private AppealDraft() {}

    public record Text(String subject, String body) {}

    /**
     * @param record the matched connection's last recorded row
     * @param cancelled the trip was cancelled
     */
    public static Text of(Instant lessonStart, int minutesLate, DelayRecord record, boolean cancelled,
            String verifyUrl, Instant expiresAt) {
        ZonedDateTime lesson = lessonStart.atZone(LeaveBy.VIENNA);
        String day = DAY.format(lesson);
        String what = cancelled ? "was cancelled" : "was " + record.reportedDelay + " min late";
        String body = "Dear form teacher,\n\n"
                + "I was marked " + minutesLate + " min late on " + day + " (lesson at " + TIME.format(lesson) + "). "
                + "My bus line " + record.line + " at " + StopNames.of(record.stopId) + " was planned for "
                + TIME.format(record.plannedAt.atZone(LeaveBy.VIENNA)) + " and " + what + ", recorded by LeoWay.\n\n"
                + "You can check the recorded delay here:\n" + verifyUrl + "\n"
                + "The link is valid until " + DATE.format(expiresAt.atZone(LeaveBy.VIENNA)) + ".\n\n"
                + "Kind regards";
        return new Text("Delay appeal: late on " + day, body);
    }
}
