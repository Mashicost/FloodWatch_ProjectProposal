import java.util.EnumMap;
import java.util.Map;

/**
 * The only sound class the game talks to.
 * To change a sound, edit its file name or volume in the constructor.
 * Java plays WAV / AIFF / AU only (NOT mp3). Use 16-bit PCM WAV.
 */
public class SoundManager {

    public enum Sound {
        RAIN, FLOOD,  WALL_UP, WALL_DOWN, WALL_EXHAUSTED, THUNDER, BLACKOUT, RESTORED, CAM_CHANGE, JUMPSCARE,
        REBOOTING, PANEL_OPEN, PANEL_CLOSE
    }

    // ENCAPSULATION: nobody outside this class can add, remove or replace sounds
    private final Map<Sound, GameSound> sounds = new EnumMap<Sound, GameSound>(Sound.class);

    public SoundManager() {
        // ---- change file names and volumes (0.0 to 1.0) here ----
        sounds.put(Sound.RAIN, new AmbientSound("rain.wav", 0.7));
        sounds.put(Sound.FLOOD, new AmbientSound("flood.wav", 0.05));

        sounds.put(Sound.WALL_UP, new SoundEffect("wall_up.wav", 1.0));
        sounds.put(Sound.WALL_DOWN, new SoundEffect("wall_down.wav", 1.0));
        sounds.put(Sound.WALL_EXHAUSTED, new SoundEffect("wall_exhausted.wav", 1.0));

        sounds.put(Sound.THUNDER, new SoundEffect("thunder.wav", 1.0));
        sounds.put(Sound.BLACKOUT, new SoundEffect("blackout.wav", 1.0));
        sounds.put(Sound.RESTORED, new SoundEffect("restored.wav", 1.0)); // a reboot finished

        sounds.put(Sound.CAM_CHANGE, new SoundEffect("cam_change.wav", 0.8));
        sounds.put(Sound.JUMPSCARE, new SoundEffect("jumpscare.wav", 1.0));

        // ---- system restart panel (TEMPLATES: swap in your own files) ----
        sounds.put(Sound.REBOOTING, new AmbientSound("rebooting.wav", 0.6)); // loops while rebooting
        sounds.put(Sound.PANEL_OPEN, new SoundEffect("panel_open.wav", 0.8));
        sounds.put(Sound.PANEL_CLOSE, new SoundEffect("panel_close.wav", 0.8));
    }

    /** POLYMORPHISM: the same call loops an AmbientSound but plays a SoundEffect once. */
    public void play(Sound s) {
        sounds.get(s).play();
    }

    /** Stops one sound, e.g. a loop. */
    public void stop(Sound s) {
        sounds.get(s).stop();
    }

    public void stopAll() {
        for (GameSound g : sounds.values()) g.stop();
    }
}
