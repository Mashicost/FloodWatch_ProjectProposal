/** INHERITANCE: a GameSound that repeats until stopped, such as rain. */
public class AmbientSound extends GameSound {

    // seconds to skip so the silence in the file is never heard (adjust these)
    private static final double TRIM_START = 1.0;
    private static final double TRIM_END = 0.5;

    public AmbientSound(String file, double volume) {
        super(file, volume);
    }

    @Override
    public void play() {
        loopTrimmed(TRIM_START, TRIM_END);
    }
}