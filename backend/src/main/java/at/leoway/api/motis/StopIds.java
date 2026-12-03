package at.leoway.api.motis;

/** MOTIS adds a dataset prefix to Austrian global stop ids; Linz AG accepts the global part. */
public final class StopIds {
    private StopIds() {}

    public static String global(String id) {
        int at = id.indexOf("at:");
        return at < 0 ? id : id.substring(at);
    }

    /** MOTIS also returns parent stations, such as ooe-2026_Pat:44:41164. */
    public static boolean nativeId(String id) { return id.contains("_at:") || id.contains("_Pat:"); }

    public static boolean globalId(String id) { return global(id).startsWith("at:"); }

    /** Platform suffixes are compared separately, never mistaken for different stations. */
    public static String station(String id) {
        String[] parts = global(id).split(":");
        return parts.length >= 3 && parts[0].equals("at")
                ? String.join(":", parts[0], parts[1], parts[2]) : global(id);
    }
}
