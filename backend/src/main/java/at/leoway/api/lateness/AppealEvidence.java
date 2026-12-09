package at.leoway.api.lateness;

import at.leoway.api.domain.DelayRecord;
import at.leoway.api.domain.LatenessEntry;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.stats.DelayStatsService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/** Finds the evidence for an appeal (#136): {@link AppealRules} with the departure's history from the statistics. */
@ApplicationScoped
public class AppealEvidence {
    /** How far back the track record of a departure looks, ending the day before the lateness. */
    public static final int HISTORY_DAYS = 60;
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    @Inject
    DelayStatsService stats;

    public Optional<AppealRules.Evidence> of(LatenessEntry e, LatenessMatch.Match m) {
        return AppealRules.evidence(LatenessResource.minutesLate(e), m.row(), () -> Optional.of(history(e, m.row())));
    }

    AppealRules.History history(LatenessEntry e, DelayRecord r) {
        LocalDate from = e.lessonDate.minusDays(HISTORY_DAYS);
        LocalDate to = e.lessonDate.minusDays(1);
        // The same departure on every weekday: one weekday alone rarely reaches DelayRisk.MIN_RUNS in 60 days.
        var h = stats.slot(r.line, r.stopId, HH_MM.format(r.plannedAt.atZone(LeaveBy.VIENNA)), from, to, e.startAt);
        return new AppealRules.History(from, to, h.summary().measuredRuns(), h.summary().lateRuns(),
                stats.lateAfterMinutes(), h.summary().p90Delay());
    }
}
