package at.leoway.api.lateness;

import at.leoway.api.domain.DelayRecord;
import at.leoway.api.domain.LatenessEntry;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.stats.DelayStatsService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Finds the evidence for an appeal (#136): {@link AppealRules} with the departure's history from
 * the statistics.
 */
@ApplicationScoped
public class AppealEvidence {
    /** How far back the track record of a departure looks, ending the day before the lateness. */
    public static final int HISTORY_DAYS = 60;

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    @Inject DelayStatsService stats;

    /**
     * Remembers the history of a departure within one request, so entries that share a line, stop,
     * planned time and lateness day run the 60-day statistics query once.
     */
    static final class Memo {
        private final Map<List<Object>, AppealRules.History> cache = new HashMap<>();
        private int loads;

        AppealRules.History get(
                List<Object> key, Function<List<Object>, AppealRules.History> loader) {
            return cache.computeIfAbsent(
                    key,
                    k -> {
                        loads++;
                        return loader.apply(k);
                    });
        }

        /** How many times the loader ran, for tests. */
        int loads() {
            return loads;
        }
    }

    public Optional<AppealRules.Evidence> of(LatenessEntry e, LatenessMatch.Match m) {
        return of(e, m, new Memo());
    }

    /**
     * The history is only read, through {@code memo}, if neither a cancellation nor a delay
     * explains the lateness.
     */
    public Optional<AppealRules.Evidence> of(LatenessEntry e, LatenessMatch.Match m, Memo memo) {
        DelayRecord r = m.row();
        List<Object> key =
                List.of(
                        r.line,
                        r.stopId,
                        HH_MM.format(r.plannedAt.atZone(LeaveBy.VIENNA)),
                        e.lessonDate,
                        e.startAt);
        return AppealRules.evidence(
                LatenessResource.minutesLate(e),
                r,
                () -> Optional.of(memo.get(key, k -> history(e, r))));
    }

    AppealRules.History history(LatenessEntry e, DelayRecord r) {
        LocalDate from = e.lessonDate.minusDays(HISTORY_DAYS);
        LocalDate to = e.lessonDate.minusDays(1);
        // The same departure on every weekday: one weekday alone rarely reaches DelayRisk.MIN_RUNS
        // in 60 days.
        var h =
                stats.slot(
                        r.line,
                        r.stopId,
                        HH_MM.format(r.plannedAt.atZone(LeaveBy.VIENNA)),
                        from,
                        to,
                        e.startAt);
        return new AppealRules.History(
                from,
                to,
                h.summary().measuredRuns(),
                h.summary().lateRuns(),
                stats.lateAfterMinutes(),
                h.summary().p90Delay());
    }
}
