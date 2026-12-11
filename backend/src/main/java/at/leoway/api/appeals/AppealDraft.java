package at.leoway.api.appeals;

import at.leoway.api.domain.DelayRecord;
import at.leoway.api.domain.LatenessEntry;
import at.leoway.api.lateness.AppealRules;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.stops.WatchedStops;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * The email a student sends their form teacher (#136, F07): line, stop, times, minutes late, the
 * proof (a delay, a cancellation or the departure's track record, #10) and the verification link.
 * No name: the student signs it in their mail app.
 */
final class AppealDraft {
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter CLOCK =
            DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);

    private AppealDraft() {}

    record Draft(String subject, String body) {}

    static Draft of(
            LatenessEntry entry,
            int minutesLate,
            DelayRecord row,
            boolean atSchool,
            AppealRules.Evidence evidence,
            String link,
            Instant expiresAt) {
        String day = DAY.format(entry.lessonDate);
        String subject = "Delay appeal: late on " + day;
        String connection =
                "line "
                        + row.line
                        + ", "
                        + (atSchool ? "arrival at " : "departure from ")
                        + WatchedStops.name(row.stopId)
                        + " planned at "
                        + clock(row.plannedAt);
        String proof =
                switch (evidence.kind()) {
                    case DELAY ->
                            "My connection that morning was delayed: "
                                    + connection
                                    + ", expected at "
                                    + clock(
                                            row.plannedAt.plus(
                                                    Duration.ofMinutes(row.reportedDelay)))
                                    + ", "
                                    + row.reportedDelay
                                    + " min late (recorded by LeoWay at "
                                    + clock(row.collectedAt)
                                    + ").";
                    case CANCELLED ->
                            "My connection that morning was cancelled: "
                                    + connection
                                    + " (recorded by LeoWay at "
                                    + clock(row.collectedAt)
                                    + ").";
                    case TRACK_RECORD -> trackRecord(connection, evidence.history());
                };
        String what =
                evidence.kind() == AppealRules.Kind.TRACK_RECORD
                        ? "these figures"
                        : "the recorded "
                                + (evidence.kind() == AppealRules.Kind.CANCELLED
                                        ? "cancellation"
                                        : "delay");
        String body =
                "Dear form teacher,\n\n"
                        + "on "
                        + day
                        + " I was marked "
                        + minutesLate
                        + " min late for my first lesson (lesson at "
                        + clock(entry.startAt)
                        + ", arrived at "
                        + clock(entry.endAt)
                        + ").\n\n"
                        + proof
                        + "\n\n"
                        + "You can check "
                        + what
                        + " here (valid until "
                        + DATE.format(expiresAt.atZone(LeaveBy.VIENNA))
                        + "):\n"
                        + link
                        + "\n\n"
                        + "The link shows only the recorded connection, no other data about me.\n\n"
                        + "Kind regards\n";
        return new Draft(subject, body);
    }

    private static String trackRecord(String connection, AppealRules.History h) {
        int percent = AppealRules.latePercent(h.lateRuns(), h.measuredRuns());
        return "My connection that morning is late very often: "
                + connection
                + ". Between "
                + DATE.format(h.from())
                + " and "
                + DATE.format(h.to())
                + " LeoWay recorded it "
                + h.measuredRuns()
                + " times, and it was more than "
                + h.lateAfterMinutes()
                + " min late "
                + h.lateRuns()
                + " times ("
                + percent
                + " %).";
    }

    private static String clock(Instant t) {
        return CLOCK.format(t.atZone(LeaveBy.VIENNA));
    }
}
