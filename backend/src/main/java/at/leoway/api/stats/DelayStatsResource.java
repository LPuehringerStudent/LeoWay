package at.leoway.api.stats;

import at.leoway.api.Errors;
import at.leoway.api.leaveby.LeaveBy;
import at.leoway.api.stats.DelayStatsService.Connection;
import at.leoway.api.stats.DelayStatsService.Summary;
import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/stats/connections")
@Tag(name = "Connection statistics")
public class DelayStatsResource {
    @Inject DelayStatsService service;

    @ConfigProperty(name = "leoway.feeds.linz-ag.stops", defaultValue = "60501780,60500120")
    List<String> watchedStops;

    private Clock clock = Clock.systemUTC();

    void useClock(Clock clock) {
        this.clock = clock;
    }

    @Schema(name = "StatisticsStop")
    public record Stop(String id, String name) {}
    @Schema(name = "ConnectionStatisticsReport")
    public record Report(LocalDate from, LocalDate to, String stop, int lateAfterMinutes,
                         List<Stop> stops, List<Connection> connections) {}

    @GET
    @Authenticated
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Rank recorded departures by late share",
            description = "Inclusive Vienna dates (YYYY-MM-DD), default last 28 days. Optional recorder stop ID. "
                    + "Missing delays and cancellations are excluded from delay metrics.")
    @APIResponse(responseCode = "200", description = "Ranked statistics and weekday breakdowns")
    @APIResponse(responseCode = "400", description = "Invalid dates, date range or stop ID")
    public Report list(@QueryParam("from") String from, @QueryParam("to") String to, @QueryParam("stop") String stop) {
        var now = clock.instant();
        LocalDate today = now.atZone(LeaveBy.VIENNA).toLocalDate();
        LocalDate end = date(to, today);
        LocalDate start = date(from, end.minusDays(27));
        if (start.isAfter(end) || ChronoUnit.DAYS.between(start, end) >= 366) {
            throw Errors.badRequest("Choose a date range of 1 to 366 days.");
        }
        if (stop != null && !stop.matches("[0-9A-Za-z:._-]{1,60}")) {
            throw Errors.badRequest("Choose a valid stop.");
        }
        List<Connection> connections = service.connections(start, end, stop, now);
        Map<String, Stop> stops = new LinkedHashMap<>();
        watchedStops.forEach(id -> stops.put(id, new Stop(id, stopName(id))));
        connections.forEach(c -> stops.putIfAbsent(c.stopId(), new Stop(c.stopId(), stopName(c.stopId()))));
        if (stop != null) stops.putIfAbsent(stop, new Stop(stop, stopName(stop)));
        return new Report(start, end, stop, service.lateAfterMinutes(), List.copyOf(stops.values()), connections);
    }

    @GET
    @Authenticated
    @Path("/csv")
    @Produces("text/csv")
    @Operation(summary = "Download the same ranked statistics and weekday breakdowns as CSV")
    @APIResponse(responseCode = "200", description = "CSV download; ISO weekday 1 is Monday, blank is the overall figure")
    @APIResponse(responseCode = "400", description = "Invalid dates, date range or stop ID")
    public Response csv(@QueryParam("from") String from, @QueryParam("to") String to, @QueryParam("stop") String stop) {
        Report report = list(from, to, stop);
        StringBuilder csv = new StringBuilder("from,to,stop_id,stop,line,planned_time,iso_weekday,late_after_minutes,"
                + "recorded_runs,measured_runs,late_runs,late_percent,average_delay_minutes,p90_delay_minutes\r\n");
        for (Connection c : report.connections()) {
            append(csv, report, c, "", c.summary());
            c.weekdays().forEach(day -> append(csv, report, c, Integer.toString(day.day()), day.summary()));
        }
        return Response.ok(csv.toString(), "text/csv; charset=UTF-8")
                .header("Content-Disposition", "attachment; filename=connection-statistics.csv").build();
    }

    private static void append(StringBuilder csv, Report report, Connection c, String weekday, Summary s) {
        csv.append(report.from()).append(',').append(report.to()).append(',')
                .append(cell(c.stopId())).append(',').append(cell(stopName(c.stopId()))).append(',')
                .append(cell(c.line())).append(',').append(c.plannedTime()).append(',').append(weekday).append(',')
                .append(report.lateAfterMinutes()).append(',').append(s.recordedRuns()).append(',')
                .append(s.measuredRuns()).append(',').append(s.lateRuns()).append(',')
                .append(number(s.latePercent())).append(',').append(number(s.averageDelay())).append(',')
                .append(number(s.p90Delay())).append("\r\n");
    }

    private static String cell(String value) {
        String trimmed = value.stripLeading();
        if (!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0) value = "'" + value;
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static String number(Double value) {
        return value == null ? "" : String.format(java.util.Locale.ROOT, "%.1f", value);
    }

    private static LocalDate date(String value, LocalDate fallback) {
        if (value == null) return fallback;
        try {
            if (value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) return LocalDate.parse(value);
        } catch (DateTimeParseException ignored) {
            // Use the same error for every invalid date.
        }
        throw Errors.badRequest("Enter dates in YYYY-MM-DD format.");
    }

    private static String stopName(String id) {
        return switch (id) {
            case "60501780" -> "Limesstraße";
            case "60500120" -> "Meixnerkreuzung";
            default -> id;
        };
    }
}
