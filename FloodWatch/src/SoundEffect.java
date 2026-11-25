/** INHERITANCE: a GameSound that plays once, such as a click or thunder. */
public class SoundEffect extends GameSound {

    public SoundEffect(String file, double volume) {
        super(file, volume);
    }

    @Override
    public void play() {
        startClip(0); // no repeats
    }
}