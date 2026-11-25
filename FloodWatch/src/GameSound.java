import java.io.BufferedInputStream;
import java.io.InputStream;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;

/**
 * Base class for every sound.
 * ABSTRACTION: it cannot be created directly, and play() has no body here.
 * ENCAPSULATION: the Clip is private, so other classes can only use play() and stop().
 */
public abstract class GameSound {

    private final Clip clip; // null if the file could not be loaded

    protected GameSound(String file, double volume) {
        clip = load(file);
        if (clip != null) setVolume(volume);
    }

    /** Each kind of sound decides for itself how it plays. */
    public abstract void play();

    public void stop() {
        if (clip != null) clip.stop();
    }

    /** For subclasses: rewind, then start with the given number of repeats. */
    protected void startClip(int repeats) {
        if (clip == null) return;
        clip.stop();
        clip.setFramePosition(0);
        clip.loop(repeats);
    }

    /** For subclasses: loop forever, skipping some seconds at the start and end of the file. */
    protected void loopTrimmed(double startSeconds, double endSeconds) {
        if (clip == null) return;
        float rate = clip.getFormat().getFrameRate(); // frames per second
        int first = (int) (startSeconds * rate);
        int last = clip.getFrameLength() - 1 - (int) (endSeconds * rate);
        if (first >= last) { // trimmed too much: use the whole file
            first = 0;
            last = clip.getFrameLength() - 1;
        }
        clip.stop();
        clip.setFramePosition(first);
        clip.setLoopPoints(first, last);
        clip.loop(Clip.LOOP_CONTINUOUSLY);
    }

    private Clip load(String file) {
        try (InputStream raw = ResourceLoader.load(file)) {
            if (raw == null) {
                System.out.println("SOUND NOT FOUND: " + file);
                return null;
            }
            // AudioSystem needs a stream that supports mark/reset
            try (AudioInputStream audio = AudioSystem.getAudioInputStream(new BufferedInputStream(raw))) {
                Clip c = AudioSystem.getClip();
                c.open(audio);
                return c;
            }
        } catch (Exception e) {
            System.out.println("CANNOT PLAY " + file + ": " + e);
            return null;
        }
    }

    private void setVolume(double volume) {
        if (!clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) return;
        FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
        float db = (float) (20 * Math.log10(Math.max(0.0001, volume)));
        gain.setValue(Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), db)));
    }
}