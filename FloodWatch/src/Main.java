import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;

/**
 * FNAF 3 style UI.
 *  - Office: wide image that pans when the mouse is near the left/right edge.
 *            Pan fully right and an arrow button fades in; click it and the SYSTEM RESTART menu
 *            flips in from the right (reboot power / reboot flood walls / exit).
 *  - Cameras: click the TV on the desk to open them (animated); click CLOSE or press SPACE to put them away.
 *            Click a camera on the map to switch to it (its cone lights up).
 *  - F11 toggles full screen, ESC closes the menu or leaves full screen.
 *
 * Everything is drawn on a fixed LOGICAL canvas (W x H) scaled to the window (letterboxed).
 * Talks to FloodEngine only through its public getters/actions (encapsulation).
 */
public class Main extends JPanel {
	private static final long serialVersionUID = 1L;
	private static final boolean START_FULLSCREEN = false;

	// ---- Logical canvas ----
	private static final int W = 1280, H = 720;
	private static final int FRAME_INSET = 26; // white camera frame
	private static final int RIGHT_EDGE = W - 52; // right-aligned text on the camera screen
	private static final int HUD_RIGHT = W - 150; // right edge of the clock; leaves room for the arrow button

	// ---- Office panning ----
	private static final double OFFICE_MIN_WIDTH = 1.25; // zoom just enough to allow panning
	private static final double OFFICE_V_ANCHOR = 0.6;
	private static final double PAN_SPEED = 800;
	private static final double EDGE = 0.25;

	// ---- Animations (seconds) ----
	private static final double FLIP_TIME = 0.32;
	private static final double PANEL_TIME = 0.35; // system menu flipping in from the right
	private static final double ARROW_TIME = 0.25; // arrow button fading in at the right end
	private static final double CAM_FPS = 12; // playback speed of camera video frames (cam3_0.jpg, cam3_1.jpg ...)
	private static final double JUMP_FPS = 24; // jumpscare frames (jump_0.jpg, jump_1.jpg ...); 25 frames = about 1 second
	private static final double JUMP_HOLD = 0.7; // seconds the last frame stays up before the game over screen

	// ---- Camera TV hotspot, in OFFICE IMAGE pixels: x, y, width, height (the CRT on the desk).
	// If you change the office art, change these numbers to wherever the TV is in the new image.
	private static final int[] TV_IMG = { 580, 595, 255, 210 };
	private final Rectangle closeRect = new Rectangle(W / 2 - 130, H - 62, 260, 44);

	// ---- System menu (opened from the arrow at the right end of the office) ----
	private static final int MENU_W = 390, MENU_H = 340;
	private static final String[] MENU_LABELS = { "reboot power", "reboot flood walls", "exit" };
	private static final int[] MENU_BASE = { 150, 186, 250 }; // text baselines inside the menu
	private final Rectangle menuRect = new Rectangle(W - MENU_W, 290, MENU_W, MENU_H);
	private final Rectangle arrowRect = new Rectangle(W - 98, H / 2 - 125, 80, 250);
	private final BufferedImage menuBuf = new BufferedImage(MENU_W, MENU_H, BufferedImage.TYPE_INT_ARGB);
	private boolean menuOpen = false;
	private boolean wasMenuOpen, wasWallReboot; // last frame's panel state, for its sounds
	private final BufferedImage panelImg; // custom system restart panel (panel.png)

	// ---- Camera map (hotspot centres in map image pixel coordinates, 362x464) ----
	private static final int MAP_IMG_W = 362, MAP_IMG_H = 464, MAP_DRAW_H = 320, SPOT_R = 26;
	private static final int[][] CAM_SPOTS = { { 140, 185 }, { 217, 185 }, { 40, 235 }, { 143, 275 }, { 217, 275 } };
	private final double mapScale = MAP_DRAW_H / (double) MAP_IMG_H;
	private final int mapX = W - (int) (MAP_IMG_W * mapScale) - 40;
	private final int mapY = H - MAP_DRAW_H - 80;

	// ---- On-screen buttons ----
	private final Rectangle wallRect = new Rectangle(55, H - 150, 270, 38);
	private final Rectangle pipeRect = new Rectangle(55, H - 100, 230, 38);
	private final Rectangle restartRect = new Rectangle(W / 2 - 110, H / 2 + 80, 220, 44);

	private final Rectangle mainMenuRect = new Rectangle(W / 2 - 110, H / 2 + 136, 220, 44); // end screens

	private FloodEngine game;
	private final DevTools dev = new DevTools(() -> game, n -> loadNight(n));
	private Timer timer;
	private final SoundManager sound = new SoundManager();
	// last frame's state, used to detect when something changes
	private boolean wasWallActive, wasBlackout, wasRebooting, wasOver;
	private double lastWallHold;
	private final BufferedImage officeImg, officeBrokenImg, mapFallback, jumpscare; // officeBrokenImg = window smashed
	private final BufferedImage[] jumpFrames; // the jumpscare animation (empty = just the still "jump" image)
	private double jumpTime = -1; // seconds since you lost; -1 while the night is still running
	private final BufferedImage[] camImages, mapImages; // mapImages[i] = map with camera i lit
	private final BufferedImage[][] camFrames; // camFrames[i] = looping video frames for camera i (empty = use the still)
	private final BufferedImage[] flipFrames; // optional pre-rendered monitor flip (flip0.png ...)
	private final StaticOverlay staticOverlay = new StaticOverlay();
	private final Animation flipAnim = new Animation(FLIP_TIME, Animation.Easing.EASE_IN_OUT);
	private final Animation panelAnim = new Animation(PANEL_TIME, Animation.Easing.EASE_OUT);
	private final Animation arrowAnim = new Animation(ARROW_TIME, Animation.Easing.EASE_OUT);
	private final BufferedImage flipBuf = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);

	private final double officeDrawW, officeDrawH, officeScale;
	private final double maxScroll;
	private double scrollX;
	private int mouseX = W / 2, mouseY = H / 2; // logical coordinates
	private boolean handCursor = false;
	private double clock = 0; // for blinking things
	private long lastNanos = System.nanoTime();

	// window -> logical canvas transform
	private double viewScale = 1, viewOffX = 0, viewOffY = 0;
	private static boolean fullscreen = false;

	/** OVERLOADED constructor: start at Night 1. */
	public Main() {
		this(1);
	}

	/** OVERLOADED constructor: start at the given night. */
	public Main(int night) {
		game = new FloodEngine(1.0, night);
		setPreferredSize(new Dimension(W, H));
		setLayout(null);
		setBackground(Color.BLACK);
		UI.loadFont("font.ttf"); // optional custom pixel font

		officeImg = loadAny("office", true);
		officeBrokenImg = loadAny("officeWindowBroken", true); // shown while the window is shattered
		mapFallback = loadAny("map", true);
		jumpscare = loadAny("jump", false);
		panelImg = loadAny("panel", true);
		jumpFrames = loadFrames("jump_"); // jump_0.jpg, jump_1.jpg ...
		camImages = new BufferedImage[game.getAreaCount()];
		mapImages = new BufferedImage[game.getAreaCount()];
		camFrames = new BufferedImage[game.getAreaCount()][];
		for (int i = 0; i < camImages.length; i++) {
			camFrames[i] = loadFrames("cam" + (i + 1) + "_"); // optional video, e.g. cam3_0.jpg, cam3_1.jpg ...
			camImages[i] = loadAny(stripExt(game.getArea(i).getImageFile()), camFrames[i].length == 0);
			mapImages[i] = loadAny("map" + (i + 1), false);
		}
		flipFrames = loadSequence("flip");
		BufferedImage[] staticFrames = loadSequence("static");
		if (staticFrames.length > 0) staticOverlay.setFrames(staticFrames);

		double iw = officeImg != null ? officeImg.getWidth() : 1920;
		double ih = officeImg != null ? officeImg.getHeight() : 1080;
		double scale = Math.max(H / ih, (W * OFFICE_MIN_WIDTH) / iw);
		officeScale = scale;
		officeDrawW = iw * scale;
		officeDrawH = ih * scale;
		maxScroll = Math.max(0, officeDrawW - W);
		scrollX = maxScroll / 2;

		addMouseMotionListener(new MouseMotionAdapter() {
			public void mouseMoved(MouseEvent e) {
				updateView();
				mouseX = toLogicalX(e.getX());
				mouseY = toLogicalY(e.getY());
			}

			public void mouseDragged(MouseEvent e) {
				mouseMoved(e);
			}
		});
		addMouseListener(new MouseAdapter() {
			public void mousePressed(MouseEvent e) {
				updateView();
				handleClick(toLogicalX(e.getX()), toLogicalY(e.getY()));
			}

			public void mouseReleased(MouseEvent e) {
				game.stopWall(); // letting go of the mouse lets go of the flood wall
			}
		});
		bindKeys();

		sound.play(SoundManager.Sound.RAIN);
		timer = new Timer(16, e -> step());
		timer.start(); // ~60 fps
	}

	// ================= Loading =================
	/** Tries base.png, base.jpg, base.jpeg so you can mix formats freely. */
	private BufferedImage loadAny(String base, boolean warn) {
		String[] exts = { ".png", ".jpg", ".jpeg" };
		for (String ext : exts) {
			try {
				java.io.InputStream in = ResourceLoader.load(base + ext);
				if (in == null) continue;
				BufferedImage img = ImageIO.read(in);
				in.close();
				if (img != null) return img;
			} catch (Exception e) {
				e.printStackTrace();
			}
		}
		if (warn) System.out.println("NOT FOUND (.png/.jpg): " + base);
		return null;
	}

	/** Loads prefix0, prefix1, ... until one is missing. */
	private BufferedImage[] loadSequence(String prefix) {
		List<BufferedImage> list = new ArrayList<BufferedImage>();
		for (int i = 0; i < 300; i++) {
			BufferedImage f = loadAny(prefix + i, false);
			if (f == null) break;
			list.add(f);
		}
		if (!list.isEmpty()) System.out.println("Loaded " + list.size() + " '" + prefix + "' frames.");
		return list.toArray(new BufferedImage[0]);
	}

	/**
	 * Loads prefix0, prefix1, ... (a video exported as frames) and scales each frame to the canvas
	 * as it loads, so big source frames don't pile up in memory. Returns an empty array if there are none.
	 */
	private BufferedImage[] loadFrames(String prefix) {
		List<BufferedImage> list = new ArrayList<BufferedImage>();
		for (int i = 0; i < 600; i++) {
			BufferedImage f = loadAny(prefix + i, false);
			if (f == null) break;
			if (f.getWidth() != W || f.getHeight() != H) {
				BufferedImage s = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
				Graphics2D sg = s.createGraphics();
				sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
				sg.drawImage(f, 0, 0, W, H, null);
				sg.dispose();
				f = s;
			}
			list.add(f);
		}
		if (!list.isEmpty()) System.out.println("Loaded " + list.size() + " '" + prefix + "' video frames.");
		return list.toArray(new BufferedImage[0]);
	}

	/** What camera i shows right now: the current video frame if it has a video, otherwise its still image. */
	private BufferedImage camFrame(int cam) {
		BufferedImage[] f = camFrames[cam];
		if (f.length > 0) return f[(int) (clock * CAM_FPS) % f.length];
		return camImages[cam];
	}

	private String stripExt(String file) {
		int dot = file.lastIndexOf('.');
		return dot < 0 ? file : file.substring(0, dot);
	}

	// ================= View transform (full screen / resizing) =================
	private void updateView() {
		viewScale = Math.min(getWidth() / (double) W, getHeight() / (double) H);
		if (viewScale <= 0) viewScale = 1;
		viewOffX = (getWidth() - W * viewScale) / 2;
		viewOffY = (getHeight() - H * viewScale) / 2;
	}

	private int toLogicalX(int sx) {
		return (int) ((sx - viewOffX) / viewScale);
	}

	private int toLogicalY(int sy) {
		return (int) ((sy - viewOffY) / viewScale);
	}

	private void toggleFullscreen() {
		Window win = SwingUtilities.getWindowAncestor(this);
		if (win instanceof JFrame) setFullscreen((JFrame) win, !fullscreen);
	}

	private static void setFullscreen(JFrame f, boolean on) {
		GraphicsDevice dev = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
		f.dispose(); // must be hidden to change decorations
		f.setUndecorated(on);
		if (on) {
			f.setResizable(false);
			dev.setFullScreenWindow(f);
		} else {
			dev.setFullScreenWindow(null);
			f.setResizable(true);
			f.pack();
			f.setLocationRelativeTo(null);
			f.setVisible(true);
		}
		fullscreen = on;
		f.requestFocus();
	}

	// ================= Game loop =================
	private void step() {
		long now = System.nanoTime();
		double dt = Math.min(0.1, (now - lastNanos) / 1e9);
		lastNanos = now;
		clock += dt;

		updateView();
		for (int i = 0; i < dev.getSpeed(); i++) game.tick(dt); // normally once; DevTools can pause or speed up
		if (game.isWon() && !wasOver) SaveData.setNight(game.getNight() + 1); // unlock the next night
		if (game.isLost()) jumpTime = Math.max(0, jumpTime) + dt; // starts at 0 on the tick you lose
		else jumpTime = -1;
		updateSounds();
		staticOverlay.update(dt);
		updateAnimations(dt);
		updatePan(dt);
		updateCursor();
		repaint();
	}

	private void updateSounds() {
		boolean wall = game.isWallActive();
		boolean blackout = game.isBlackout();
		boolean rebooting = game.getTask() == Office.Task.REBOOT;
		boolean over = game.isOver();

		// ---- flood wall ----
		if (wall && !wasWallActive) {
			sound.play(SoundManager.Sound.WALL_UP);
		} else if (!wall && wasWallActive) {
			boolean exhausted = lastWallHold <= 0.15; // almost no hold time was left
			sound.play(exhausted ? SoundManager.Sound.WALL_EXHAUSTED : SoundManager.Sound.WALL_DOWN);
		}

		// ---- blackout: the lightning strike and blackout always play together ----
		if (blackout && !wasBlackout) {
			sound.play(SoundManager.Sound.THUNDER);
			sound.play(SoundManager.Sound.BLACKOUT);
		}

		// ---- system restart panel flipping in / out ----
		if (!over && menuOpen != wasMenuOpen) {
			sound.play(menuOpen ? SoundManager.Sound.PANEL_OPEN : SoundManager.Sound.PANEL_CLOSE);
		}

		// ---- rebooting (power or flood walls): loop while busy, chime when one finishes ----
		boolean wallReboot = game.isRebootingWalls();
		boolean busyNow = rebooting || wallReboot, busyBefore = wasRebooting || wasWallReboot;
		if (busyNow && !busyBefore) sound.play(SoundManager.Sound.REBOOTING);
		if (!busyNow && busyBefore) sound.stop(SoundManager.Sound.REBOOTING);
		if ((wasRebooting && !rebooting) || (wasWallReboot && !wallReboot)) sound.play(SoundManager.Sound.RESTORED);

		// ---- night ended: silence everything ----
		if (over && !wasOver) {
			sound.stopAll();
			if (game.isLost()) sound.play(SoundManager.Sound.JUMPSCARE); // after stopAll, so rain doesn't cut it off
		}

		wasWallActive = wall;
		wasBlackout = blackout;
		wasRebooting = rebooting;
		wasWallReboot = wallReboot;
		wasMenuOpen = menuOpen;
		wasOver = over;
		lastWallHold = wall ? game.getWallHoldLeft() : 0;
	}

	private boolean atRightEnd() {
		return scrollX >= maxScroll - 1;
	}

	/** The engine decides the state; the animations just chase it smoothly. */
	private void updateAnimations(double dt) {
		if (game.isOver() || game.isMonitorUp()) menuOpen = false;
		flipAnim.setTarget(game.isMonitorUp());
		flipAnim.update(dt);
		panelAnim.setTarget(menuOpen);
		panelAnim.update(dt);
		arrowAnim.setTarget(atRightEnd() && !menuOpen && !game.isMonitorUp() && !game.isOver());
		arrowAnim.update(dt);
	}

	/** Mouse near the left/right edge scrolls the office. Faster the closer to the edge. */
	private void updatePan(double dt) {
		if (game.isMonitorUp() || game.isOver() || menuOpen || dev.covers(mouseX, mouseY)) return;
		double edgePx = W * EDGE;
		if (mouseX < edgePx) {
			scrollX -= PAN_SPEED * dt * (1 - mouseX / edgePx);
		} else if (mouseX > W - edgePx) {
			scrollX += PAN_SPEED * dt * (1 - (W - mouseX) / edgePx);
		}
		scrollX = Math.max(0, Math.min(maxScroll, scrollX));
	}

	/** Opens or closes the cameras (ignored while an animation is running or the menu is open). */
	private void toggleCameras() {
		if (flipAnim.isAnimating() || menuOpen || !panelAnim.isClosed()) return;
		if (game.toggleMonitor() && game.isMonitorUp()) staticOverlay.pulse(0.25);
	}

	/** The TV's rectangle on screen right now (it moves as the office pans). */
	private Rectangle2D.Double tvRect() {
		double x0 = -scrollX, y0 = -(officeDrawH - H) * OFFICE_V_ANCHOR;
		return new Rectangle2D.Double(x0 + TV_IMG[0] * officeScale, y0 + TV_IMG[1] * officeScale,
				TV_IMG[2] * officeScale, TV_IMG[3] * officeScale);
	}

	private Rectangle2D.Double windowRect() {
		double scaleX = officeDrawW / 1920.0;
		double scaleY = officeDrawH / 1080.0;

		double x0 = -scrollX;
		double y0 = -(officeDrawH - H) * OFFICE_V_ANCHOR;

		return new Rectangle2D.Double(
				x0 + 565 * scaleX,
				y0 + 320 * scaleY,
				250 * scaleX,
				255 * scaleY
		);
	}

	private boolean tvUsable() {
		return !game.isOver() && !game.isMonitorUp() && flipAnim.isClosed() && !game.isBlackout() && !game.isBusy()
				&& !menuOpen && panelAnim.isClosed();
	}

	/** The arrow only works once it has (almost) finished fading in at the right end of the office. */
	private boolean arrowUsable() {
		return !game.isOver() && !game.isMonitorUp() && flipAnim.isClosed() && !menuOpen && panelAnim.isClosed()
				&& arrowAnim.getProgress() > 0.6;
	}

	/** Hand cursor over anything clickable. */
	private void updateCursor() {
		boolean hand = false;
		if (dev.covers(mouseX, mouseY)) {
			hand = dev.overButton(mouseX, mouseY);
		} else if (!game.isOver()) {
			if (game.isMonitorUp() && flipAnim.isOpen()) {
				hand = closeRect.contains(mouseX, mouseY) || wallRect.contains(mouseX, mouseY)
						|| hitCamSpot(mouseX, mouseY) >= 0;
			} else if (!game.isMonitorUp() && flipAnim.isClosed()) {
				if (menuOpen) {
					int i = menuHit(mouseX, mouseY);
					hand = panelAnim.isOpen() && i >= 0 && menuEnabled(i);
				} else {
					hand = (arrowUsable() && arrowRect.contains(mouseX, mouseY))
							|| (tvUsable() && tvRect().contains(mouseX, mouseY))
							|| (game.isWindowBroken() && windowRect().contains(mouseX, mouseY))
							|| (game.isPipeBurst() && pipeRect.contains(mouseX, mouseY));
				}
			}
		} else {
			hand = canRestart() && (mainMenuRect.contains(mouseX, mouseY)
					|| (!allNightsDone() && restartRect.contains(mouseX, mouseY)));
		}
		if (hand != handCursor) {
			handCursor = hand;
			setCursor(Cursor.getPredefinedCursor(hand ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
		}
	}

	private void selectCam(int i) {
		if (i != game.getCurrentCam() && game.selectCam(i)) {
			staticOverlay.pulse(0.3);
			sound.play(SoundManager.Sound.CAM_CHANGE);
		}
	}

	/** True once the last night has been won. */
	private boolean allNightsDone() {
		return game.isWon() && game.getNight() == FloodEngine.MAX_NIGHT;
	}

	/** The main end-screen action: next night after a win, retry after a loss. */
	private void continueFromEndScreen() {
		if (allNightsDone()) returnToMenu();
		else loadNight(game.isWon() ? game.getNight() + 1 : game.getNight());
	}

	private void returnToMenu() {
		timer.stop();
		sound.stopAll();
		Window win = SwingUtilities.getWindowAncestor(this);
		if (win instanceof JFrame) showMenu((JFrame) win);
	}

	/** Starts a fresh night (the engine clamps the number to a valid night). */
	private void loadNight(int night) {
		game = new FloodEngine(1.0, night);
		jumpTime = -1;
		scrollX = maxScroll / 2;
		menuOpen = false;
		flipAnim.setTarget(false, true);
		panelAnim.setTarget(false, true);
		arrowAnim.setTarget(false, true);
		sound.stopAll();
		wasWallActive = wasBlackout = wasRebooting = wasOver = false;
		wasWallReboot = wasMenuOpen = false;
		lastWallHold = 0;
		sound.play(SoundManager.Sound.RAIN);
	}

	// ================= System menu =================
	private Rectangle menuItemRect(int i) {
		return new Rectangle(menuRect.x + 16, menuRect.y + MENU_BASE[i] - 26, MENU_W - 32, 36);
	}

	/** Index of the menu row under the point, or -1. */
	private int menuHit(int x, int y) {
		for (int i = 0; i < MENU_LABELS.length; i++) {
			if (menuItemRect(i).contains(x, y)) return i;
		}
		return -1;
	}

	private boolean menuEnabled(int i) {
		switch (i) {
			case 0:
				return !game.isBusy();
			case 1:
				return game.canRebootWalls();
			default:
				return true;
		}
	}

	private String menuLabel(int i) {
		if (i == 0 && game.getTask() == Office.Task.REBOOT) {
			return "rebooting... " + (int) Math.ceil(game.getTaskTimeLeft()) + "s";
		}
		if (i == 1 && game.isRebootingWalls()) {
			return "rebooting... " + (int) Math.ceil(game.getWallsRebootLeft()) + "s";
		}
		return MENU_LABELS[i];
	}

	private String[] menuHint(int i) {
		switch (i) {
			case 0:
				return new String[] { "+25% POWER", "FLOOD RISES FASTER WHILE REBOOTING" };
			case 1:
				if (game.isRebootingWalls()) return new String[] { "FLOOD WALLS ARE OFFLINE", "UNTIL THE REBOOT FINISHES" };
				if (game.areWallsFailed()) {
					return new String[] { "FLOOD WALLS MALFUNCTIONED",
							"REBOOT TO RESTORE THEM (" + (int) FloodEngine.WALLS_REBOOT_TIME + "s)" };
				}
				return new String[] { "RESTORES THE FLOOD WALLS",
						"OFFLINE FOR " + (int) FloodEngine.WALLS_REBOOT_TIME + "s WHILE REBOOTING" };
			default:
				return new String[0];
		}
	}

	private void handleMenuClick(int x, int y) {
		int i = menuHit(x, y);
		if (i < 0 || !menuEnabled(i)) return;
		switch (i) {
			case 0:
				game.reboot(); // the menu stays open so you can watch the progress
				break;
			case 1:
				game.rebootWalls();
				break;
			default:
				menuOpen = false;
				break;
		}
	}

	// ================= Input =================
	private int hitCamSpot(int x, int y) {
		for (int i = 0; i < CAM_SPOTS.length && i < game.getAreaCount(); i++) {
			double cx = mapX + CAM_SPOTS[i][0] * mapScale;
			double cy = mapY + CAM_SPOTS[i][1] * mapScale;
			if (Math.hypot(x - cx, y - cy) <= SPOT_R * mapScale) return i;
		}
		return -1;
	}

	private void handleClick(int x, int y) {
		if (dev.click(x, y)) return;
		if (game.isOver()) {
			if (!canRestart()) return;
			if (mainMenuRect.contains(x, y)) returnToMenu();
			else if (!allNightsDone() && restartRect.contains(x, y)) continueFromEndScreen();
			return;
		}
		if (game.isMonitorUp() && flipAnim.isOpen()) {
			if (closeRect.contains(x, y)) toggleCameras();
			else if (wallRect.contains(x, y)) game.startWall(); // hold the mouse to keep it up
			else {
				int cam = hitCamSpot(x, y);
				if (cam >= 0) selectCam(cam);
			}
		} else if (!game.isMonitorUp() && flipAnim.isClosed()) {
			if (menuOpen) {
				if (panelAnim.isOpen()) handleMenuClick(x, y);
			} else if (arrowUsable() && arrowRect.contains(x, y)) {
				menuOpen = true;
			} else if (tvUsable() && tvRect().contains(x, y)) {
				toggleCameras();
			} else if (game.isWindowBroken() && windowRect().contains(mouseX, mouseY)){
				game.patchWindow();
			} else if (game.isPipeBurst() && pipeRect.contains(x, y)) {
				game.fixPipe();
			}
		}
	}

	/** The mouse runs the whole game; the only keys left are for DevTools and full screen. */
	private void bindKeys() {
		bindKey("F3", () -> dev.toggle());
		bindKey("F11", () -> toggleFullscreen());
		bindKey("ESCAPE", () -> {
			if (menuOpen) menuOpen = false;
			else if (fullscreen) toggleFullscreen();
		});
	}

	private void bindKey(String key, Runnable r) {
		getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key), key);
		getActionMap().put(key, new AbstractAction() {
			private static final long serialVersionUID = 1L;

			public void actionPerformed(ActionEvent e) {
				r.run();
			}
		});
	}

	// ================= Drawing =================
	private void quality(Graphics2D g) {
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
	}

	@Override
	protected void paintComponent(Graphics g0) {
		Graphics2D g = (Graphics2D) g0;
		updateView();
		g.setColor(Color.BLACK);
		g.fillRect(0, 0, getWidth(), getHeight()); // letterbox bars

		g.translate(viewOffX, viewOffY);
		g.scale(viewScale, viewScale);
		g.clipRect(0, 0, W, H);
		quality(g);

		drawScene(g);
		dev.draw(g); // on top of everything
	}

	private void drawScene(Graphics2D g) {
		if (game.isLost()) {
			drawJumpscare(g);
			if (canRestart()) {
				UI.box(g, restartRect, "RETRY NIGHT");
				UI.box(g, mainMenuRect, "MAIN MENU");
			}
			return;
		}
		if (game.isWon()) {
			UI.textCenter(g, "6 AM", W / 2, H / 2 - 20, 80, Color.WHITE);
			String msg = allNightsDone() ? "All " + FloodEngine.MAX_NIGHT + " nights survived. The barangay is safe!"
					: "You kept the barangay dry. Night " + game.getNight() + " survived!";
			UI.textCenter(g, msg, W / 2, H / 2 + 30, 24, Color.WHITE);
			if (!allNightsDone()) UI.box(g, restartRect, "NEXT NIGHT");
			UI.box(g, mainMenuRect, "MAIN MENU");
			return;
		}

		double p = flipAnim.getProgress();
		if (p <= 0) {
			drawOffice(g);
		} else if (p >= 1) {
			drawCameraScreen(g);
		} else if (flipFrames.length > 0) {
			// pre-rendered flip animation: pick the frame that matches the progress
			int idx = Math.min(flipFrames.length - 1, (int) (p * flipFrames.length));
			g.drawImage(flipFrames[idx], 0, 0, W, H, null);
		} else {
			drawOffice(g);
			drawFlipping(g, p);
		}
		drawHud(g);
	}

	/**
	 * Procedural monitor flip: the camera screen is rendered to an off-screen image, then drawn as a
	 * trapezoid that rises from the bottom edge. The top edge is narrower while the screen is tilted
	 * back, which gives a cheap perspective effect.
	 */
	private void drawFlipping(Graphics2D g, double p) {
		g.setColor(new Color(0, 0, 0, (int) (150 * p))); // office dims as the monitor rises
		g.fillRect(0, 0, W, H);

		Graphics2D bg = flipBuf.createGraphics();
		quality(bg);
		drawCameraScreen(bg);
		bg.dispose();

		double h = H * p; // projected height of the screen
		double topScale = 0.55 + 0.45 * p; // width of the top edge relative to the bottom
		int strip = 4;
		for (int sy = 0; sy < H; sy += strip) {
			double t0 = sy / (double) H, t1 = Math.min(H, sy + strip) / (double) H;
			int dy0 = (int) Math.round(H - h * (1 - t0));
			int dy1 = (int) Math.round(H - h * (1 - t1));
			if (dy1 <= dy0) continue;
			int dw = (int) (W * (topScale + (1 - topScale) * t0));
			int dx = (W - dw) / 2;
			g.drawImage(flipBuf, dx, dy0, dx + dw, dy1, 0, sy, W, Math.min(H, sy + strip), null);
		}
	}

	// ---------- Office (pannable) ----------
	private void drawOffice(Graphics2D g) {
		int x0 = (int) -scrollX;
		int y0 = (int) (-(officeDrawH - H) * OFFICE_V_ANCHOR);
		BufferedImage office = game.isWindowBroken() && officeBrokenImg != null ? officeBrokenImg : officeImg;
		if (office != null) { // both images are stretched to the same size, so panning and the TV hotspot line up
			g.drawImage(office, x0, y0, (int) officeDrawW, (int) officeDrawH, null);
		} else {
			g.setPaint(new GradientPaint(0, 0, new Color(15, 20, 28), 0, H, new Color(35, 40, 50)));
			g.fillRect(0, 0, W, H);
		}

		int waterH = (int) (H * 0.7 * game.getWaterLevel() / 100.0);
		g.setColor(new Color(40, 110, 200, 130));
		g.fillRect(0, H - waterH, W, waterH);

		UI.vignette(g, W, H, 170);
		if (game.isBlackout()) {
			g.setColor(new Color(0, 0, 0, 215));
			g.fillRect(0, 0, W, H);
		}
		drawTvHint(g);
		drawArrow(g);
		drawMenu(g);

		if (game.isWindowBroken()) {
			UI.textCenter(g, "WINDOW SHATTERED - rain is blowing in",
					W / 2, 205, 22, new Color(255, 70, 70));

			drawWindowHint(g);
		}
		if (game.isBlackout()) {
			UI.textCenter(g, "BLACKOUT - REBOOT POWER FROM THE MENU AT THE RIGHT", W / 2, 240, 24, new Color(255, 70, 70));
		}
		if (game.isPipeBurst()) {
			UI.textCenter(g, "OFFICE PIPE BURST", W / 2, 275, 22, new Color(255, 70, 70));
			UI.box(g, pipeRect, "FIX PIPE", !game.isBusy());
		}
		if (game.getTask() == Office.Task.FIX) {
			UI.textCenter(g, "REPAIRING PIPE... " + (int) Math.ceil(game.getTaskTimeLeft()) + "s", W / 2, H / 2, 26, Color.ORANGE);
		}
		if (game.getTask() == Office.Task.PATCH) {
			UI.textCenter(g, "PATCHING WINDOW... " + (int) Math.ceil(game.getTaskTimeLeft()) + "s", W / 2, H / 2, 26, Color.ORANGE);
		}
	}

	/**
	 * A faint outline on the TV; becomes solid and brighter on hover.
	 */
	private void drawTvHint(Graphics2D g) {
		if (!tvUsable()) return;

		Rectangle2D.Double r = tvRect();
		boolean hover = r.contains(mouseX, mouseY);

		int alpha = hover ? 255 : 70;

		g.setColor(new Color(255, 255, 255, alpha));
		g.setStroke(new BasicStroke(hover ? 4 : 2));
		g.drawRect((int) r.x, (int) r.y, (int) r.width, (int) r.height);
		g.setStroke(new BasicStroke(1));

		if (hover) {
			UI.textCenter(g, "CLICK TO OPEN CAMERAS",
					(int) r.getCenterX(), (int) r.y - 14, 18, Color.WHITE);
		}
	}

	/**
	 * A faint outline around the broken window; becomes solid on hover.
	 */
	private void drawWindowHint(Graphics2D g) {
		if (!game.isWindowBroken()) return;

		Rectangle2D.Double r = windowRect();
		boolean hover = r.contains(mouseX, mouseY);

		int alpha = hover ? 255 : 70;

		g.setColor(new Color(255, 255, 255, alpha));
		g.setStroke(new BasicStroke(hover ? 4 : 2));
		g.drawRect((int) r.x, (int) r.y, (int) r.width, (int) r.height);
		g.setStroke(new BasicStroke(1));

		if (hover) {
			UI.textCenter(g, "CLICK TO PATCH WINDOW",
					(int) r.getCenterX(), (int) r.y - 14, 18, Color.WHITE);
		}
	}

	/** The arrow button: only visible once the office is scrolled all the way right; it slides in and fades up. */
	private void drawArrow(Graphics2D g) {
		double v = arrowAnim.getProgress();
		if (v <= 0) return;
		boolean hover = arrowRect.contains(mouseX, mouseY);
		double pulse = hover ? 1.0 : 0.72 + 0.18 * Math.sin(clock * 3);
		Color tint = game.isBlackout() ? new Color(255, 70, 70) : Color.WHITE; // red = you need the menu
		Rectangle r = new Rectangle(arrowRect);
		r.x += (int) ((1 - v) * 50);
		UI.sideArrow(g, r, (float) (v * pulse), tint);
	}

	/**
	 * The system restart menu. It is drawn flat into menuBuf while opening/closing and then blitted as
	 * vertical strips hinged on the right edge of the screen, so it looks like it flips in from the right
	 * (the free edge is shorter while it swings, a cheap perspective effect).
	 */
	private void drawMenu(Graphics2D g) {
		double p = panelAnim.getProgress();
		if (p <= 0) return;
		if (p >= 1) {
			Graphics2D mg = (Graphics2D) g.create();
			mg.translate(menuRect.x, menuRect.y);
			drawMenuContents(mg, true);
			mg.dispose();
			return;
		}
		Graphics2D bg = menuBuf.createGraphics();
		bg.setComposite(AlphaComposite.Clear);
		bg.fillRect(0, 0, MENU_W, MENU_H);
		bg.setComposite(AlphaComposite.SrcOver);
		quality(bg);
		drawMenuContents(bg, false);
		bg.setComposite(AlphaComposite.SrcAtop); // shade the panel while it is turned away
		bg.setColor(new Color(0, 0, 0, (int) (150 * (1 - p))));
		bg.fillRect(0, 0, MENU_W, MENU_H);
		bg.dispose();

		double vw = MENU_W * p; // visible width
		double freeEdge = 0.55 + 0.45 * p; // height of the free (left) edge relative to the hinge
		double cy = menuRect.y + MENU_H / 2.0;
		int strip = 3;
		for (double dx = 0; dx < vw; dx += strip) {
			double t = dx / vw; // 0 = free edge, 1 = hinge on the right
			double dh = MENU_H * (freeEdge + (1 - freeEdge) * t);
			int sx0 = Math.min(MENU_W - 1, (int) (t * MENU_W));
			int sx1 = Math.min(MENU_W, Math.max(sx0 + 1, (int) (Math.min(dx + strip, vw) / vw * MENU_W)));
			int x0 = (int) Math.round(W - vw + dx);
			int x1 = (int) Math.round(W - vw + Math.min(dx + strip, vw));
			g.drawImage(menuBuf, x0, (int) Math.round(cy - dh / 2), x1, (int) Math.round(cy + dh / 2),
					sx0, 0, sx1, MENU_H, null);
		}
	}

	/** Menu artwork in local coordinates (0,0 = top-left of the menu). */
	private void drawMenuContents(Graphics2D g, boolean interactive) {
		if (panelImg != null) {
			g.drawImage(panelImg, 0, 0, MENU_W, MENU_H, null);
		} else { // plain panel if panel.png is missing
			g.setColor(new Color(34, 34, 34));
			g.fillRect(0, 0, MENU_W, MENU_H);
			g.setColor(new Color(118, 118, 118));
			g.setStroke(new BasicStroke(8));
			g.drawRect(4, 4, MENU_W - 8, MENU_H - 8);
			g.setStroke(new BasicStroke(1));
		}

		boolean rebooting = game.getTask() == Office.Task.REBOOT;
		boolean wallsRebooting = game.isRebootingWalls();
		UI.text(g, "system restart", 28, 52, 22, Color.WHITE);

		// the ">>" prompt grows while a reboot is in progress
		int n = 2;
		if (rebooting) n += (int) Math.round(10 * (1 - game.getTaskTimeLeft() / FloodEngine.REBOOT_TIME));
		else if (wallsRebooting) n += (int) Math.round(10 * (1 - game.getWallsRebootLeft() / FloodEngine.WALLS_REBOOT_TIME));
		StringBuilder prompt = new StringBuilder();
		for (int i = 0; i < n; i++) prompt.append('>');
		UI.text(g, prompt.toString(), 28, 84, 22, Color.WHITE);

		int hover = interactive ? menuHit(mouseX, mouseY) : -1;
		for (int i = 0; i < MENU_LABELS.length; i++) {
			boolean on = menuEnabled(i);
			Color c = on ? Color.WHITE : new Color(255, 255, 255, 90);
			if ((i == 0 && rebooting) || (i == 1 && wallsRebooting)) c = new Color(235, 205, 20);
			else if (i == 1 && game.areWallsFailed() && on) c = new Color(255, 70, 70); // malfunction: needs a reboot
			UI.text(g, menuLabel(i), 28, MENU_BASE[i], 22, c);
			if (i == hover && on && (int) (clock * 2) % 2 == 0) { // blinking block cursor like the FNAF 3 menu
				g.setColor(Color.WHITE);
				g.fillRect(MENU_W - 56, MENU_BASE[i] - 20, 14, 24);
			}
		}
		if (hover >= 0) {
			String[] hint = menuHint(hover);
			for (int k = 0; k < hint.length; k++) {
				UI.text(g, hint[k], 28, 292 + k * 22, 14, new Color(170, 170, 170));
			}
		}
	}

	// ---------- Cameras ----------
	private void drawCameraScreen(Graphics2D g) {
		Area a = game.getCurrentArea();
		BufferedImage img = camFrame(game.getCurrentCam());
		boolean dead = a.isFlooded() || game.isBlackout();
		if (img != null) {
			g.drawImage(img, 0, 0, W, H, null);
		} else {
			g.setPaint(new GradientPaint(0, 0, new Color(10, 15, 30), 0, H, new Color(40, 50, 60)));
			g.fillRect(0, 0, W, H);
		}
		int waterH = (int) (H * 0.55 * a.getLevel() / 100.0);
		g.setColor(new Color(40, 110, 200, 120));
		g.fillRect(0, H - waterH, W, waterH);

		if (game.getWallTarget() == game.getCurrentCam()) { // wall is being held on this camera
			g.setColor(new Color(170, 170, 170, 230));
			g.fillRect(0, H - 250, W, 24);
			UI.text(g, "FLOOD WALL HOLDING  " + String.format("%.1f", game.getWallHoldLeft()) + "s", 55, H - 232, 16, Color.BLACK);
		}

		// Security-camera static: light grain on a live feed, solid static on a dead one.
		if (dead) staticOverlay.draw(g, W, H, 1.0f);
		else staticOverlay.draw(g, W, H);

		if (dead) {
			UI.textCenter(g, a.isFlooded() ? "CAMERA LOST - AREA FLOODED" : "NO POWER", W / 2, H / 2, 30, Color.WHITE);
		}

		UI.frameBorder(g, W, H, FRAME_INSET);
		if ((int) (clock * 1.5) % 2 == 0) { // blinking red REC dot
			g.setColor(new Color(220, 20, 20));
			g.fillOval(410, 52, 24, 24);
		}

		// area name above the map, like "Show Stage" in FNAF 1
		UI.textRight(g, a.getName(), RIGHT_EDGE, mapY - 44, 34, Color.WHITE);
		UI.textRight(g, "FLOOD " + (int) a.getLevel() + "%  " + floodStatus(a), RIGHT_EDGE, mapY - 14, 18,
				new Color(150, 200, 255));

		boolean act = !game.isBusy() && !game.isBlackout();
		drawWallButton(g, a, act);
		UI.box(g, closeRect, "CLOSE CAMERAS");
		drawMap(g);
	}

	private String floodStatus(Area a) {
		if (a.isFlooded()) return "FLOODED";
		if (game.getWallTarget() == game.getCurrentCam()) return "WALL HOLDING";
		if (a.isPaused()) return "PAUSED " + (int) Math.ceil(a.getPauseLeft()) + "s";
		if (a.isActive()) return "RISING";
		return "DRY";
	}

	/** Hold-to-use button with a bar: remaining hold time while held, recharge progress otherwise. */
	private void drawWallButton(Graphics2D g, Area a, boolean act) {
		String label;
		double frac;
		Color bar;
		boolean offline = game.areWallsFailed() || game.isRebootingWalls();
		if (game.isWallActive()) {
			label = "HOLDING  " + String.format("%.1f", game.getWallHoldLeft()) + "s";
			frac = game.getWallHoldLeft() / FloodWall.MAX_HOLD;
			bar = new Color(80, 160, 255);
		} else if (game.isRebootingWalls()) {
			label = "WALLS REBOOTING  " + (int) Math.ceil(game.getWallsRebootLeft()) + "s";
			frac = 1 - game.getWallsRebootLeft() / FloodEngine.WALLS_REBOOT_TIME;
			bar = new Color(235, 205, 20);
		} else if (game.areWallsFailed()) {
			label = "WALLS OFFLINE - REBOOT";
			frac = 0;
			bar = new Color(225, 35, 35);
		} else if (game.isPipeBurst()) {
			label = "NO PRESSURE: FIX PIPE";
			frac = 0;
			bar = new Color(225, 35, 35);
		} else if (game.isWornOut(game.getCurrentCam())) {
			label = "WORN OUT: SWITCH CAMS";
			frac = 0;
			bar = new Color(225, 35, 35);
		} else if (!game.isWallReady()) {
			label = "RECHARGING  " + (int) Math.ceil(game.getWallCooldownLeft()) + "s";
			frac = 1 - game.getWallCooldownLeft() / FloodWall.COOLDOWN;
			bar = new Color(150, 150, 150);
		} else {
			label = "HOLD: FLOOD WALL";
			frac = 1;
			bar = new Color(40, 200, 80);
		}
		boolean enabled = game.isWallActive() || (act && !offline && !game.isPipeBurst() && !game.isWornOut(game.getCurrentCam()) && game.isWallReady() && !a.isFlooded());
		UI.box(g, wallRect, label, enabled);
		int bx = wallRect.x + 4, by = wallRect.y + wallRect.height - 9, bw = wallRect.width - 8;
		g.setColor(new Color(0, 0, 0, 160));
		g.fillRect(bx, by, bw, 5);
		g.setColor(bar);
		g.fillRect(bx, by, (int) (bw * Math.max(0, Math.min(1, frac))), 5);
	}

	private void drawMap(Graphics2D g) {
		int cur = game.getCurrentCam();
		boolean hasLit = mapImages[cur] != null;
		BufferedImage m = hasLit ? mapImages[cur] : mapFallback;
		int mw = (int) (MAP_IMG_W * mapScale), mh = MAP_DRAW_H;
		g.setColor(new Color(0, 0, 0, 150));
		g.fillRect(mapX - 6, mapY - 6, mw + 12, mh + 12);
		if (m != null) g.drawImage(m, mapX, mapY, mw, mh, null);
		if (!hasLit && cur < CAM_SPOTS.length) { // no per-camera lit map yet: ring the active camera
			double cx = mapX + CAM_SPOTS[cur][0] * mapScale;
			double cy = mapY + CAM_SPOTS[cur][1] * mapScale;
			g.setColor(Color.WHITE);
			g.setStroke(new BasicStroke(2));
			int r = (int) (SPOT_R * mapScale);
			g.drawOval((int) cx - r, (int) cy - r, 2 * r, 2 * r);
			g.setStroke(new BasicStroke(1));
		}
	}

	// ---------- HUD (shared by office and cameras) ----------
	private void drawHud(Graphics2D g) {
		// top-left: lightning bolt + power %, usage bars underneath
		int pw = (int) Math.ceil(game.getPower());
		Color pc = pw <= 20 && ((int) (clock * 3) % 2 == 0) ? new Color(255, 70, 70) : Color.WHITE;
		UI.bolt(g, 54, 94);
		UI.text(g, pw + "%", 92, 134, 42, pc);
		UI.usageBars(g, 54, 156, game.getUsage());

		// top-right: vertical water tube next to the clock and night
		UI.textRight(g, game.getClockText(), HUD_RIGHT, 136, 52, Color.WHITE);
		UI.textRight(g, "Night " + game.getNight(), HUD_RIGHT, 181, 22, Color.WHITE);
		int tubeW = 58, tubeH = 130;
		int tubeX = HUD_RIGHT - UI.textWidth(g, "12 AM", 52) - 28 - tubeW; // fixed spot, so it doesn't jump each hour
		UI.waterTube(g, tubeX, 70, tubeW, tubeH, game.getWaterLevel() / 100.0, clock * 2.5, new Color(72, 108, 255));

		// alerts appear as a bordered box at the top centre (like the MUTE CALL button)
		if (game.hasAlert()) {
			String s = game.getAlert();
			int w = UI.textWidth(g, s, 20) + 36;
			UI.box(g, new Rectangle(W / 2 - w / 2, 104, w, 40), s);
		}
	}

	// ---------- Jumpscare ----------
	/** How long the jumpscare frames take to play. */
	private double jumpAnimTime() {
		return jumpFrames.length / JUMP_FPS;
	}

	/** The scare has played and the last frame has been held: the game over screen can show. */
	private boolean jumpDone() {
		return jumpTime >= jumpAnimTime() + JUMP_HOLD;
	}

	/** Winning can restart straight away; losing has to wait for the jumpscare to finish. */
	private boolean canRestart() {
		return !game.isLost() || jumpDone();
	}

	/**
	 * Phase 1: the frames play once, with a violent shake and a burst of static.
	 * Phase 2: the last frame is held for JUMP_HOLD seconds.
	 * Phase 3: red tint, "YOU DROWNED" and the restart button.
	 */
	private void drawJumpscare(Graphics2D g) {
		boolean animating = jumpTime < jumpAnimTime();
		BufferedImage frame = jumpscare; // fallback when there are no frames
		if (jumpFrames.length > 0) {
			frame = jumpFrames[Math.min(jumpFrames.length - 1, (int) (Math.max(0, jumpTime) * JUMP_FPS))];
		}
		if (frame != null) {
			if (animating) { // draw slightly oversized so the shake never shows black edges
				int sx = (int) (Math.sin(jumpTime * 97) * 9), sy = (int) (Math.cos(jumpTime * 83) * 9);
				g.drawImage(frame, -12 + sx, -12 + sy, W + 24, H + 24, null);
			} else {
				g.drawImage(frame, 0, 0, W, H, null);
			}
		}
		if (animating) {
			staticOverlay.draw(g, W, H, 0.3f);
			return;
		}
		if (jumpDone()) {
			g.setColor(new Color(150, 0, 0, 160));
			g.fillRect(0, 0, W, H);
			UI.textCenter(g, "YOU DROWNED", W / 2, H / 2 - 20, 70, Color.WHITE);
			UI.textCenter(g, "An alligator found you in the flood...", W / 2, H / 2 + 30, 24, Color.WHITE);
		}
	}

	public static void main(String[] args) {
		SwingUtilities.invokeLater(() -> {
			JFrame f = new JFrame("FloodWatch");
			f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
			showMenu(f);
			f.pack();
			f.setLocationRelativeTo(null);
			f.setVisible(true);
			if (START_FULLSCREEN) setFullscreen(f, true);
		});
	}

	private static void showMenu(JFrame f) {
		MainMenu menu = new MainMenu(night -> startGame(f, night)); // NEW GAME / CONTINUE call startGame
		f.setContentPane(menu);
		f.revalidate();
		f.repaint();
		menu.requestFocusInWindow();
	}

	/** Replaces the menu with the game inside the same window (keeps full screen if it is on). */
	private static void startGame(JFrame f, int night) {
		Main game = new Main(night);
		f.setContentPane(game);
		f.revalidate();
		f.repaint();
		game.requestFocusInWindow();
	}
}


