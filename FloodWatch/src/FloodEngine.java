import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Game rules. ENCAPSULATION: all state is private; the UI only sees getters and
 * validated action methods, and never touches Area, Office or FloodWall directly.
 * POLYMORPHISM: areas and hazards are stored by their base types (Area, Hazard)
 * and each subclass behaves differently when the same method is called.
 *
 * FLOOD MODEL
 *  - The flood starts at the river (CAM 3) only. Nothing else rises.
 *  - When the river reaches 100 % it overflows and the flood spreads: every other area starts rising.
 *  - Each area has its own constant base rate; the flood does not speed up as the hours pass.
 *  - A burst pipe also starts an area flooding on its own (3x speed) until fixed.
 *  - You lose when every area is fully flooded; you win by surviving until 6 AM.
 *
 * NIGHTS
 *  - There are MAX_NIGHT nights. Later nights wear the flood walls faster (below).
 *  - NIGHT_DIFFICULTY can also make the flood faster on a given night.
 *
 * FLOOD WALL MALFUNCTION (works like the audio lures in FNAF 3)
 *  - The walls have "health" that starts at WALL_HEALTH_MAX each night.
 *  - Every time you raise the wall, the health drops by the night number (Night 1: never drops).
 *  - When a press would take it to 0 or below, the walls malfunction and that press does nothing.
 *  - "reboot flood walls" in the system menu takes WALLS_REBOOT_TIME seconds and restores full health.
 */
public class FloodEngine {
	// ---- Tunables (balance here; each area's flood rate is in its own subclass) ----
	public static final int MAX_NIGHT = 3;
	private static final double[] NIGHT_DIFFICULTY = { 1.0, 1.0, 1.0 }; // flood speed, Night 1..3
	public static final double NIGHT_SECONDS = 360; // real seconds for 12AM -> 6AM
	public static final double REBOOT_TIME = 8;
	public static final double PATCH_TIME = 3;
	public static final double FIX_TIME = 4;
	public static final double DEFAULT_TICK = 0.1;
	public static final double WALL_HEALTH_MAX = 10; // like "Audio Health" in FNAF 3
	public static final double WALLS_REBOOT_TIME = 5; // seconds the walls are offline while rebooting

	private final List<Area> areas = new ArrayList<Area>();
	private final List<Hazard> hazards = new ArrayList<Hazard>();
	private final Office office = new Office();
	private final FloodWall wall = new FloodWall();
	private final Random rng = new Random();
	private final double difficulty; // 1.0 = normal
	private final int night; // 1..MAX_NIGHT, also how much each wall press wears the walls
	private int wallTarget = -1; // which camera the wall is currently holding
	private double wallHealth = WALL_HEALTH_MAX;
	private boolean wallsFailed = false;
	private double wallsRebootLeft = 0;
	private double elapsed = 0;
	private boolean won = false;
	private boolean lost = false;
	private String alert = "";
	private double alertTime = 0;
	// DevTools switches
	private boolean devFloodFrozen = false;
	private boolean devNoHazards = false;
	private boolean devInfinitePower = false;


	/** OVERLOADED constructor: normal difficulty, Night 1. */
	public FloodEngine() {
		this(1.0);
	}

	/** OVERLOADED constructor: custom difficulty multiplier, Night 1. */
	public FloodEngine(double difficulty) {
		this(difficulty, 1);
	}

	/** OVERLOADED constructor: custom difficulty and night number (1-MAX_NIGHT). */
	public FloodEngine(double difficulty, int night) {
		this.difficulty = difficulty;
		this.night = Math.max(1, Math.min(MAX_NIGHT, night));
		// list order = camera order (index 0 is CAM 1)
		areas.add(new LoneHouseArea()); // CAM 1 top-left
		areas.add(new RubbleLotArea()); // CAM 2 top-right
		areas.add(new RiverArea()); // CAM 3 river (flood source)
		areas.add(new OfficeRoadArea()); // CAM 4 lower-left
		areas.add(new BasketballCourtArea()); // CAM 5 lower-right
		hazards.add(new BlackoutHazard(0.003));
		hazards.add(new WindowHazard(0.006));
		hazards.add(new PipeBurstHazard(0.006));

		for (Area a : areas) if (a.isFloodSource()) a.activate(); // only the source rises at first
		raise("THE RIVER IS RISING - WATCH CAM 3", 6);
	}

	// ================= Read-only access for the UI =================
	public int getAreaCount() {
		return areas.size();
	}

	public Area getArea(int i) {
		return areas.get(i);
	}

	public List<Area> getAreas() {
		return Collections.unmodifiableList(areas);
	}

	public Area getCurrentArea() {
		return areas.get(office.getCurrentCam());
	}

	public int getNight() {
		return night;
	}

	public boolean isMonitorUp() {
		return office.isMonitorUp();
	}

	public int getCurrentCam() {
		return office.getCurrentCam();
	}

	public double getPower() {
		return office.getPower();
	}

	public boolean isBlackout() {
		return office.isBlackout();
	}

	public boolean isWindowBroken() {
		return office.isWindowBroken();
	}

	public Office.Task getTask() {
		return office.getTask();
	}

	public double getTaskTimeLeft() {
		return office.getTaskTime();
	}

	public boolean isBusy() {
		return office.isBusy();
	}

	public int getUsage() {
		return office.getUsage(wall.isActive() ? 1 : 0);
	}

	// ---- flood wall state ----
	public boolean isWallActive() {
		return wall.isActive();
	}

	public boolean isWallReady() {
		return wall.isReady();
	}

	public double getWallHoldLeft() {
		return wall.getHoldLeft();
	}

	public double getWallCooldownLeft() {
		return wall.getCooldownLeft();
	}

	/** Camera index the wall is holding, or -1 if it is not active. */
	public int getWallTarget() {
		return wall.isActive() ? wallTarget : -1;
	}

	/** True once the walls have malfunctioned; they stay offline until rebooted. */
	public boolean areWallsFailed() {
		return wallsFailed;
	}

	public boolean isRebootingWalls() {
		return wallsRebootLeft > 0;
	}

	public double getWallsRebootLeft() {
		return wallsRebootLeft;
	}

	/** Remaining wall health (0..WALL_HEALTH_MAX). The player is never shown this, it is for debugging. */
	public double getWallHealth() {
		return wallHealth;
	}

	public boolean isWon() {
		return won;
	}

	public boolean isLost() {
		return lost;
	}

	public boolean isOver() {
		return won || lost;
	}

	public String getAlert() {
		return alert;
	}

	public boolean hasAlert() {
		return alertTime > 0;
	}

	public double getWaterLevel() {
		double sum = 0;
		for (Area a : areas) sum += a.getLevel();
		return sum / areas.size();
	}

	public int countFlooded() {
		int n = 0;
		for (Area a : areas) if (a.isFlooded()) n++;
		return n;
	}

	public double getHour() {
		return elapsed / (NIGHT_SECONDS / 6.0);
	}

	public String getClockText() {
		int h = (int) getHour();
		return (h == 0 ? 12 : h) + " AM";
	}

	// ================= Hooks used by Hazard subclasses =================
	public void causeBlackout() {
		releaseWall();
		office.setBlackout(true);
		office.setMonitorUp(false);
	}

	public void setWindowBroken(boolean broken) {
		office.setWindowBroken(broken);
	}

	/** OVERLOADED: show an alert for the default 4 seconds. */
	private void raise(String msg) {
		raise(msg, 4);
	}

	/** OVERLOADED: show an alert for a custom time. */
	private void raise(String msg, double seconds) {
		alert = msg;
		alertTime = seconds;
	}

	// ================= Game loop =================
	/** OVERLOADED: advance one default step (0.1 s). */
	public void tick() {
		tick(DEFAULT_TICK);
	}

	/** OVERLOADED: advance by dt seconds. */
	public void tick(double dt) {
		if (isOver()) return;
		elapsed += dt;
		if (alertTime > 0) alertTime -= dt;
		if (elapsed >= NIGHT_SECONDS) {
			won = true;
			return;
		}
		updateTask(dt);
		updateWallReboot(dt);
		updateWall(dt);
		updateFlood(dt);
		updatePower(dt);
		rollHazards(dt);

		if (getWaterLevel() >= 99.99) {
			lost = true; // alligator jumpscare
			office.setMonitorUp(false);
		}
	}

	private void updateTask(double dt) {
		switch (office.updateTask(dt)) {
			case PATCH:
				office.setWindowBroken(false);
				break;
			case FIX:
				getCurrentArea().setPipeBurst(false);
				break;
			case REBOOT:
				office.setBlackout(false);
				office.addPower(Office.REBOOT_GAIN);
				break;
			default:
				break;
		}
	}

	/** Counts down the flood wall reboot; when it finishes the walls are fully repaired. */
	private void updateWallReboot(double dt) {
		if (wallsRebootLeft <= 0) return;
		wallsRebootLeft -= dt;
		if (wallsRebootLeft <= 0) {
			wallsRebootLeft = 0;
			wallHealth = WALL_HEALTH_MAX;
			wallsFailed = false;
			raise("FLOOD WALLS BACK ONLINE");
		}
	}

	/** Applies the wall's reductions to the area it is holding. */
	private void updateWall(double dt) {
		boolean wasActive = wall.isActive();
		wall.update(dt);
		if (wallTarget < 0) return;
		Area target = areas.get(wallTarget);
		int ticks = wall.consumeTicks();
		for (int i = 0; i < ticks; i++) target.reduceWater(FloodWall.REDUCTION);
		if (wasActive && !wall.isActive()) target.pauseFlood(); // hit the 10 s limit
	}

	private void updateFlood(double dt) {
		if (devFloodFrozen) return;
		// game effects that scale every area's own base rate
		double effects = difficulty * NIGHT_DIFFICULTY[night - 1];
		effects *= 1 + 0.15 * countFlooded(); // flooded areas speed up the rest
		if (office.isWindowBroken()) effects *= 1.5;
		if (office.getTask() == Office.Task.REBOOT) effects *= 2;

		for (int i = 0; i < areas.size(); i++) {
			Area a = areas.get(i);
			a.tickPause(dt);
			if (a.isFlooded()) continue;
			if (!a.isActive() && !a.isPipeBurst()) continue; // flood hasn't reached it yet
			if (wall.isActive() && i == wallTarget) continue; // held back by the wall

			// polymorphism: each subclass supplies its own base rate
			double rate = a.getBaseFloodRate() * effects * (0.7 + rng.nextDouble() * 0.6);
			double pipe = a.isPipeBurst() ? 3 : 1;
			if (a.addWater(rate * dt, pipe)) {
				if (a.isFloodSource()) {
					spreadFlood();
				} else {
					raise(a.getName() + " HAS FLOODED - CAMERA LOST");
				}
			}
		}
	}

	/** The river overflowed: every other area starts to flood. */
	private void spreadFlood() {
		for (Area a : areas) a.activate();
		raise("THE RIVER HAS OVERFLOWED - FLOOD IS SPREADING", 6);
	}

	private void updatePower(double dt) {
		if (devInfinitePower) {
			office.addPower(100);
			return;
		}
		if (office.isBlackout() || office.getTask() == Office.Task.REBOOT) return;
		office.addPower(-office.getDrainPerSecond(wall.isActive() ? 1 : 0) * dt);
		if (office.isPowerEmpty()) {
			causeBlackout();
			raise("POWER DEPLETED - REBOOT REQUIRED");
		}
	}

	private void rollHazards(double dt) {
		if (devNoHazards) return;
		for (Hazard h : hazards) { // polymorphism: each Hazard acts differently
			if (rng.nextDouble() < h.getChancePerSecond() * dt && h.canTrigger(this)) {
				raise(h.trigger(this, rng));
			}
		}
	}

	// ================= Player actions =================
	private boolean canAct() {
		return !isOver() && !office.isBusy();
	}

	public boolean toggleMonitor() {
		if (!canAct() || office.isBlackout()) return false;
		releaseWall(); // putting the monitor down lets go of the wall
		office.setMonitorUp(!office.isMonitorUp());
		return true;
	}

	/** OVERLOADED: select a camera by index. */
	public boolean selectCam(int i) {
		if (!canAct() || !office.isMonitorUp() || i < 0 || i >= areas.size()) return false;
		if (i != office.getCurrentCam()) releaseWall(); // the wall only works on the camera you watch
		office.setCurrentCam(i);
		return true;
	}

	/** OVERLOADED: select a camera by area name, e.g. selectCam("river"). */
	public boolean selectCam(String areaName) {
		for (int i = 0; i < areas.size(); i++) {
			if (areas.get(i).getName().equalsIgnoreCase(areaName)) return selectCam(i);
		}
		return false;
	}

	/**
	 * OVERLOADED: start holding the flood wall on the camera currently being viewed.
	 * Each press wears the walls by the night number; the press that would use them up malfunctions instead.
	 */
	public boolean startWall() {
		if (!canAct() || office.isBlackout() || !office.isMonitorUp()) return false;
		if (getCurrentArea().isFlooded()) return false;
		if (wallsFailed || wallsRebootLeft > 0) return false; // offline or rebooting
		if (night > 1 && wall.isReady() && wallHealth - night <= 0) { // this press would wear them out
			wallHealth = 0;
			wallsFailed = true;
			raise("FLOOD WALL MALFUNCTION - REBOOT THE FLOOD WALLS", 5);
			return false;
		}
		if (!wall.start()) return false; // already held, or still recharging
		if (night > 1) wallHealth -= night; // Night 1: the walls never wear out
		wallTarget = office.getCurrentCam();
		return true;
	}

	/** OVERLOADED: switch to the given camera, then start holding the wall there. */
	public boolean startWall(int cam) {
		return selectCam(cam) && startWall();
	}

	/** Let go of the flood wall. Starts the 15 s recharge. */
	public boolean stopWall() {
		if (!wall.isActive()) return false;
		releaseWall();
		return true;
	}

	/** Ends an activation: starts the cooldown and pauses the area for a few seconds. */
	private void releaseWall() {
		if (!wall.isActive()) return;
		wall.release();
		if (wallTarget >= 0) areas.get(wallTarget).pauseFlood();
	}

	/** Can the player reboot the flood walls right now? */
	public boolean canRebootWalls() {
		return canAct() && !office.isBlackout() && !wall.isActive() && wallsRebootLeft <= 0;
	}

	/** Reboot the flood walls from the system menu: offline for WALLS_REBOOT_TIME s, then fully repaired. */
	public boolean rebootWalls() {
		if (!canRebootWalls()) return false;
		wallsRebootLeft = WALLS_REBOOT_TIME;
		return true;
	}

	/** Patch the window with wood (booth view only). */
	public boolean patchWindow() {
		if (!canAct() || !office.isWindowBroken() || office.isMonitorUp()) return false;
		office.startTask(Office.Task.PATCH, PATCH_TIME);
		return true;
	}

	/** Fix the burst pipe in the area on camera; locks you on that camera. */
	public boolean fixPipe() {
		if (!canAct() || office.isBlackout() || !office.isMonitorUp()) return false;
		if (!getCurrentArea().isPipeBurst()) return false;
		releaseWall();
		office.startTask(Office.Task.FIX, FIX_TIME);
		return true;
	}

	/** Reboot the generator: restores power, but flooding doubles while it runs. */
	public boolean reboot() {
		if (!canAct()) return false;
		releaseWall();
		office.setMonitorUp(false);
		office.startTask(Office.Task.REBOOT, REBOOT_TIME);
		return true;
	}

	// ================= DevTools (testing only) =================
	public double getElapsed() {
		return elapsed;
	}

	public boolean isDevFloodFrozen() {
		return devFloodFrozen;
	}

	public boolean isDevNoHazards() {
		return devNoHazards;
	}

	public boolean isDevInfinitePower() {
		return devInfinitePower;
	}

	public void devToggleFloodFrozen() {
		devFloodFrozen = !devFloodFrozen;
	}

	public void devToggleHazards() {
		devNoHazards = !devNoHazards;
	}

	public void devToggleInfinitePower() {
		devInfinitePower = !devInfinitePower;
	}

	/** Move the clock to the next full hour. Water levels are not advanced. */
	public void devSkipHour() {
		if (isOver()) return;
		double hour = NIGHT_SECONDS / 6.0;
		elapsed = Math.min(NIGHT_SECONDS, ((int) getHour() + 1) * hour);
		if (elapsed >= NIGHT_SECONDS) won = true;
	}

	public void devWin() {
		if (isOver()) return;
		releaseWall();
		elapsed = NIGHT_SECONDS;
		won = true;
	}

	public void devLose() {
		if (isOver()) return;
		releaseWall();
		lost = true;
		office.setMonitorUp(false);
	}

	public void devToggleBlackout() {
		if (isOver()) return;
		if (office.isBlackout()) {
			office.setBlackout(false);
			office.addPower(100);
		} else {
			causeBlackout();
		}
	}

	public void devBreakWalls() {
		if (isOver()) return;
		releaseWall();
		wallHealth = 0;
		wallsFailed = true;
		wallsRebootLeft = 0;
	}

	public void devRepairWalls() {
		wallHealth = WALL_HEALTH_MAX;
		wallsFailed = false;
		wallsRebootLeft = 0;
	}

	public void devChangeWater(int cam, double amount) {
		if (isOver()) return;
		Area a = areas.get(cam);
		boolean wasFlooded = a.isFlooded();
		a.devSetLevel(a.getLevel() + amount);
		if (!wasFlooded && a.isFlooded() && a.isFloodSource()) spreadFlood();
	}

	public void devTogglePipe(int cam) {
		if (isOver()) return;
		Area a = areas.get(cam);
		a.setPipeBurst(!a.isPipeBurst());
	}
}
