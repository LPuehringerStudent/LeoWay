package at.leoway.api.appeals;

import at.leoway.api.domain.DelayRecord;
import at.leoway.api.domain.LatenessEntry;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.stops.WatchedStops;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * The email a student sends their form teacher (#136, F07). The spec's default content until the form teachers answer
 * #10: line, stop, times, minutes late and the verification link. No name: the student signs it in their mail app.
 */
final class AppealDraft {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);

    private AppealDraft() {}

    record Draft(String subject, String body) {}

    static Draft of(LatenessEntry entry, int minutesLate, DelayRecord row, boolean atSchool, String link,
            Instant expiresAt) {
        String day = DAY.format(entry.lessonDate);
        String subject = "Delay appeal: late on " + day;
        int delay = row.reportedDelay;
        Instant actual = row.plannedAt.plus(Duration.ofMinutes(delay));
        String event = atSchool ? "arrival at" : "departure from";
        String body = "Dear form teacher,\n\n"
                + "on " + day + " I was marked " + minutesLate + " min late for my first lesson (lesson at "
                + clock(entry.startAt) + ", arrived at " + clock(entry.endAt) + ").\n\n"
                + "My connection that morning was delayed: line " + row.line + ", " + event + " "
                + WatchedStops.name(row.stopId) + " planned at " + clock(row.plannedAt) + ", expected at "
                + clock(actual) + ", " + delay + " min late (recorded by LeoWay at " + clock(row.collectedAt)
                + ").\n\n"
                + "You can check the recorded delay here (valid until "
                + DATE.format(expiresAt.atZone(LeaveBy.VIENNA)) + "):\n" + link + "\n\n"
                + "The link shows only the recorded delay, no other data about me.\n\n"
                + "Kind regards\n";
        return new Draft(subject, body);
    }

    private static String clock(Instant t) {
        return CLOCK.format(t.atZone(LeaveBy.VIENNA));
    }
}
