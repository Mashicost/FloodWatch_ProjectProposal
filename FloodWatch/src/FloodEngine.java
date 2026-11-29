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
 *  - When the river reaches SPREAD_LEVEL % the flood spreads to the other areas chosen for this night.
 *  - AREAS_PER_NIGHT sets how many areas flood, river included; the others are picked at random.
 *  - Each area has its own constant base rate; the flood does not speed up as the hours pass.
 *  - You lose when every area in this night's flood is full; you win by surviving until 6 AM.
 *
 * NIGHTS
 *  - There are MAX_NIGHT nights. Later nights allow fewer wall uses on one camera.
 *  - NIGHT_DIFFICULTY can also make the flood faster on a given night.
 *
 * OFFICE PIPE BURST
 *  - The flood wall has no pressure until the pipe is fixed from the booth (FIX_TIME s).
 *
 * FLOOD WALL FAILURE (like the audio lures in FNAF 3)
 *  - Using the wall too many times on one camera (USE_LIMIT) makes the next press fail.
 *  - "reboot flood walls" in the system menu brings the walls back (WALLS_REBOOT_TIME s).
 *  - That camera stays worn out until the wall is held on ANOTHER camera for RELIEF_HOLD s,
 *    so rebooting alone never lets the player camp.
 */
public class FloodEngine {
	// ---- Tunables (balance here; each area's flood rate is in its own subclass) ----
	public static final int MAX_NIGHT = 3;
	private static final double[] NIGHT_DIFFICULTY = { 1.0, 1.0, 0.9 }; // flood speed, Night 1..3
	public static final double SPREAD_LEVEL = 80; // river % at which the other areas start flooding
	private static final int[] AREAS_PER_NIGHT = { 2, 3, 5 }; // areas that flood on Night 1..3, river included
	private static final int[] USE_LIMIT = { 4, 3, 3 }; // wall uses on one camera before it fails, Night 1..3
	public static final double RELIEF_HOLD = 3; // hold this long elsewhere to rest the other cameras
	public static final double NIGHT_SECONDS = 360; // real seconds for 12AM -> 6AM
	public static final double REBOOT_TIME = 8;
	public static final double PATCH_TIME = 3;
	public static final double FIX_TIME = 4;
	public static final double DEFAULT_TICK = 0.1;
	public static final double WALLS_REBOOT_TIME = 10; // seconds the walls are offline while rebooting

	private final List<Area> areas = new ArrayList<Area>();
	private final List<Area> floodPlan = new ArrayList<Area>(); // areas that flood tonight
	private boolean spread = false; // has the flood left the river yet?
	private final List<Hazard> hazards = new ArrayList<Hazard>();
	private final Office office = new Office();
	private final FloodWall wall = new FloodWall();
	private final Random rng = new Random();
	private final double difficulty; // 1.0 = normal
	private final int night; // 1..MAX_NIGHT, also how much each wall press wears the walls
	private int wallTarget = -1; // which camera the wall is currently holding
	private int[] wallUses; // wall uses on each camera since it was last rested
	private int wornCam = -1; // camera whose overuse made the walls fail, or -1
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

		planFlood();
		wallUses = new int[areas.size()];
		raise("THE RIVER IS RISING - WATCH CAM 3", 6);
	}

	/** Picks tonight's areas: the source, plus random others. Only the source starts rising. */
	private void planFlood() {
		List<Area> others = new ArrayList<Area>();
		for (Area a : areas) {
			if (a.isFloodSource()) {
				floodPlan.add(a);
				a.activate();
			} else {
				others.add(a);
			}
		}
		Collections.shuffle(others, rng);
		for (int i = 0; floodPlan.size() < AREAS_PER_NIGHT[night - 1]; i++) floodPlan.add(others.get(i));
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

	public boolean isPipeBurst() {
		return office.isPipeBurst();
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

	/** True if the wall cannot be used on this camera until it has been used somewhere else. */
	public boolean isWornOut(int cam) {
		return cam == wornCam;
	}

	/** Uses on this camera since it was last rested. The player is never shown this; it is for DevTools. */
	public int getWallUses(int cam) {
		return wallUses[cam];
	}

	public int getWallUseLimit() {
		return USE_LIMIT[night - 1];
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

	/** Average level of tonight's areas (the water tube); 100 means the night is lost. */
	public double getWaterLevel() {
		double sum = 0;
		for (Area a : floodPlan) sum += a.getLevel();
		return sum / floodPlan.size();
	}

	/** True if this camera's area is one of those that flood tonight. */
	public boolean isInFloodPlan(int cam) {
		return floodPlan.contains(areas.get(cam));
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

	public void burstPipe() {
		releaseWall();
		office.setPipeBurst(true);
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
				office.setPipeBurst(false);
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
		if (wall.isActive() && FloodWall.MAX_HOLD - wall.getHoldLeft() >= RELIEF_HOLD) restOtherCameras(wallTarget);
		if (wasActive && !wall.isActive()) target.pauseFlood(); // hit the 10 s limit
	}

	/** Holding the wall on one camera long enough rests every other camera. */
	private void restOtherCameras(int used) {
		for (int i = 0; i < wallUses.length; i++) if (i != used) wallUses[i] = 0;
		if (wornCam != used) wornCam = -1;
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
			if (!a.isActive()) continue; // flood hasn't reached it (or never will tonight)
			if (wall.isActive() && i == wallTarget) continue; // held back by the wall

			// polymorphism: each subclass supplies its own base rate
			double rate = a.getBaseFloodRate() * effects * (0.7 + rng.nextDouble() * 0.6);
			if (a.addWater(rate * dt)) raise(a.getName() + " HAS FLOODED - CAMERA LOST");
		}
		checkSpread();
	}

	/** Once per night, when the river reaches SPREAD_LEVEL, tonight's other areas start to flood. */
	private void checkSpread() {
		if (spread) return;
		for (Area source : areas) {
			if (!source.isFloodSource() || source.getLevel() < SPREAD_LEVEL) continue;
			spread = true;
			List<String> names = new ArrayList<String>();
			for (Area a : floodPlan) {
				if (a == source) continue;
				a.activate();
				names.add(a.getName());
			}
			String where = names.size() == areas.size() - 1 ? "ALL AREAS" : String.join(" AND ", names);
			raise("RIVER OVERFLOWING - FLOOD SPREADING TO " + where, 6);
		}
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
	 * The press after a camera's use limit makes the walls fail instead.
	 */
	public boolean startWall() {
		if (!canAct() || office.isBlackout() || !office.isMonitorUp()) return false;
		if (getCurrentArea().isFlooded()) return false;
		if (wallsFailed || wallsRebootLeft > 0) return false; // offline or rebooting
		if (office.isPipeBurst()) return false; // no pressure
		int cam = office.getCurrentCam();
		if (cam == wornCam) {
			raise("WALL WORN OUT HERE - USE IT ON ANOTHER CAMERA");
			return false;
		}
		if (wall.isReady() && wallUses[cam] >= getWallUseLimit()) { // used too much on this camera
			wallsFailed = true;
			wornCam = cam;
			raise("FLOOD WALL FAILED - REBOOT THE FLOOD WALLS", 5);
			return false;
		}
		if (!wall.start()) return false; // already held, or still recharging
		wallUses[cam]++;
		wallTarget = cam;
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

	/** Fix the office pipe (booth view only). */
	public boolean fixPipe() {
		if (!canAct() || !office.isPipeBurst() || office.isMonitorUp()) return false;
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
		wallsFailed = true;
		wallsRebootLeft = 0;
	}

	public void devRepairWalls() {
		java.util.Arrays.fill(wallUses, 0);
		wornCam = -1;
		wallsFailed = false;
		wallsRebootLeft = 0;
	}

	public void devChangeWater(int cam, double amount) {
		if (isOver()) return;
		Area a = areas.get(cam);
		a.devSetLevel(a.getLevel() + amount);
		checkSpread();
	}

	public void devTogglePipe() {
		if (isOver()) return;
		if (office.isPipeBurst()) office.setPipeBurst(false);
		else burstPipe();
	}
}
