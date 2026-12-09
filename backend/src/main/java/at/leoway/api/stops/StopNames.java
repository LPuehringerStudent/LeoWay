package at.leoway.api.stops;

/** Names of the stops the recorder watches. Unknown stops show their ID. */
public final class StopNames {
    private StopNames() {}

    public static String of(String id) {
        return switch (id) {
            case "60501780" -> "Limesstraße";
            case "60500120" -> "Meixnerkreuzung";
            default -> id;
        };
    }
}
