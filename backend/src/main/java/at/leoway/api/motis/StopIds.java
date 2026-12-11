package at.leoway.api.motis;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.regex.Pattern;

/**
 * MOTIS adds a dataset prefix to Austrian global stop ids ({@code linzag-2026_at:44:41084:0:0});
 * Linz AG accepts the global part. The prefix contains the timetable year and the year's data is
 * deleted after it ends, so LeoWay saves the id without the prefix ({@code at:44:41084:0:0}, the
 * "canonical" id) and adds the prefix of the year it plans for.
 */
public final class StopIds {
    private static final Pattern CANONICAL = Pattern.compile("P?at:[0-9]+:[0-9]+(:[0-9A-Za-z]+)*");
    private static final Pattern NATIVE = Pattern.compile("([a-z0-9]+)-([0-9]{4})_(P?at:.+)");

    private StopIds() {}

    public static String global(String id) {
        int at = id.indexOf("at:");
        return at < 0 ? id : id.substring(at);
    }

    /** MOTIS also returns parent stations, such as ooe-2026_Pat:44:41164. */
    public static boolean nativeId(String id) {
        return id.contains("_at:") || id.contains("_Pat:");
    }

    public static boolean globalId(String id) {
        return global(id).startsWith("at:");
    }

    /** A MOTIS id without its dataset prefix, as saved in routes. */
    public static boolean canonicalId(String id) {
        return CANONICAL.matcher(id).matches();
    }

    /** Drops the dataset prefix ({@code linzag-2026_}); other ids are returned unchanged. */
    public static String canonical(String id) {
        var m = NATIVE.matcher(id);
        return m.matches() ? m.group(3) : id;
    }

    /** The MOTIS id of {@code canonical} in dataset {@code name} of timetable year {@code year}. */
    public static String nativeFor(String canonical, String name, int year) {
        return name + "-" + year + "_" + canonical;
    }

    /** Platform suffixes are compared separately, never mistaken for different stations. */
    public static String station(String id) {
        String[] parts = global(id).split(":");
        return parts.length >= 3 && parts[0].equals("at")
                ? String.join(":", parts[0], parts[1], parts[2])
                : global(id);
    }

    /**
     * Timetable years to try for a trip on {@code day}, best first. Austrian timetable years change
     * on the second Sunday of December: from then on the next year's data holds the trips. The
     * other year comes second, because the data of both years is loaded around the change.
     */
    public static List<Integer> years(LocalDate day) {
        LocalDate change =
                LocalDate.of(day.getYear(), 12, 1)
                        .with(TemporalAdjusters.dayOfWeekInMonth(2, DayOfWeek.SUNDAY));
        int year = day.getYear();
        return day.isBefore(change) ? List.of(year, year + 1) : List.of(year + 1, year);
    }
}
