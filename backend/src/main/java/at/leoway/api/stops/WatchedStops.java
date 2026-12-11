package at.leoway.api.stops;

/**
 * Names of the stops the delay recorder watches, so records and statistics can show a name instead
 * of an id.
 */
public final class WatchedStops {
    private WatchedStops() {}

    /** The stop's name, or the id itself for a stop that isn't watched. */
    public static String name(String id) {
        return switch (id) {
            case "60501780" -> "Limesstraße";
            case "60500120" -> "Meixnerkreuzung";
            default -> id;
        };
    }
}
