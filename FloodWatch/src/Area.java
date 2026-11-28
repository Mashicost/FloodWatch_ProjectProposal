/**
 * One camera-covered location (abstract parent class with the shared flooding mechanics).
 * ENCAPSULATION: every field is private; outside code can only use the methods below,
 * so an Area can never be put in an invalid state (e.g. level above 100).
 * INHERITANCE: every location has its own subclass, which supplies its constant flooding rate
 * through getBaseFloodRate().
 *
 * An area only floods once it is ACTIVE. The flood source starts active; every other area is
 * activated when the flood spreads to it (or when a pipe bursts there).
 */
public abstract class Area {
	private final String name;
	private final String imageFile; // looked up in Resources/
	private double level = 0; // 0-100
	private boolean flooded = false;
	private boolean active = false; // water is rising here
	private double pauseLeft = 0; // seconds the flood is held back
	private boolean pipeBurst = false;

	protected Area(String name, String imageFile) {
		this.name = name;
		this.imageFile = imageFile;
	}

	// ---- Getters ----
	public String getName() {
		return name;
	}

	public String getImageFile() {
		return imageFile;
	}

	public double getLevel() {
		return level;
	}

	public boolean isFlooded() {
		return flooded;
	}

	public boolean isActive() {
		return active;
	}

	public boolean isPaused() {
		return pauseLeft > 0;
	}

	public double getPauseLeft() {
		return pauseLeft;
	}

	public boolean isPipeBurst() {
		return pipeBurst;
	}

	// ---- Polymorphic behaviour: subclasses override these ----
	/** This area's constant base flooding rate, in % per second. */
	public abstract double getBaseFloodRate();

	/** True only for the area where the flood begins and spreads from. */
	public boolean isFloodSource() {
		return false;
	}

	// ---- Controlled mutators ----
	public void setPipeBurst(boolean burst) {
		if (!flooded) pipeBurst = burst;
	}

	/** DevTools only: force the water level. Below 100 also un-floods the area. */
	public void devSetLevel(double value) {
		level = Math.max(0, Math.min(100, value));
		flooded = level >= 100;
		if (flooded) {
			active = true;
			pipeBurst = false;
			pauseLeft = 0;
		}
	}

	/** The flood has reached this area; water starts rising. */
	public void activate() {
		if (!flooded) active = true;
	}

	/** OVERLOADED: hold the flood back for the default time after a wall use. */
	public void pauseFlood() {
		pauseFlood(FloodWall.PAUSE_AFTER);
	}

	/** OVERLOADED: hold the flood back for a custom time. */
	public void pauseFlood(double seconds) {
		pauseLeft = Math.max(pauseLeft, seconds);
	}

	public void tickPause(double dt) {
		if (pauseLeft > 0) pauseLeft = Math.max(0, pauseLeft - dt);
	}

	/** OVERLOADED: add an exact amount of water. Returns true if this just flooded the area. */
	public boolean addWater(double amount) {
		return addWater(amount, 1.0);
	}

	/** OVERLOADED: add water with an extra multiplier (e.g. x3 for a burst pipe). */
	public boolean addWater(double amount, double multiplier) {
		if (flooded || pauseLeft > 0) return false;
		level = Math.min(100, level + amount * multiplier);
		if (level >= 100) {
			flooded = true;
			active = true;
			pipeBurst = false;
			pauseLeft = 0;
			return true;
		}
		return false;
	}

	/** OVERLOADED: remove water (the flood wall). A fully flooded area cannot be drained. */
	public void reduceWater(double amount) {
		reduceWater(amount, 0);
	}

	/** OVERLOADED: remove water but never go below the given floor. */
	public void reduceWater(double amount, double floor) {
		if (flooded) return;
		level = Math.max(floor, level - amount);
	}

	@Override
	public String toString() {
		return name + " (" + (int) level + "%)";
	}
}
