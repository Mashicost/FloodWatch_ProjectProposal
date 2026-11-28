import java.util.prefs.Preferences;

/**
 * Remembers which night CONTINUE starts on, between runs of the game.
 * ENCAPSULATION: the rest of the game only uses getNight() / setNight() / reset().
 * If the system refuses to store it, progress still lasts until the game is closed.
 */
public final class SaveData {
    private static final String KEY = "night";
    private static int night = load();

    private SaveData() {
    }

    public static int getNight() {
        return night;
    }

    public static void setNight(int n) {
        night = clamp(n);
        try {
            Preferences p = Preferences.userRoot().node("floodwatch");
            p.putInt(KEY, night);
            p.flush();
        } catch (Exception e) {
            System.out.println("Could not save progress: " + e);
        }
    }

    public static void reset() {
        setNight(1);
    }

    private static int load() {
        try {
            return clamp(Preferences.userRoot().node("floodwatch").getInt(KEY, 1));
        } catch (Exception e) {
            System.out.println("Could not load progress: " + e);
            return 1;
        }
    }

    private static int clamp(int n) {
        return Math.max(1, Math.min(FloodEngine.MAX_NIGHT, n));
    }
}
