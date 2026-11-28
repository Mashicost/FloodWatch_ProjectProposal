import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.imageio.ImageIO;
import javax.swing.*;

/**
 * Main menu template.
 * BACKGROUND (put in Resources): numbered frames menu0.jpg, menu1.jpg ... for a loop,
 * or one picture called menu.jpg / menu.png. With neither, a plain gradient is shown.
 * CONTROLS: mouse, or UP / DOWN and ENTER.
 */
public class MainMenu extends JPanel {
    private static final long serialVersionUID = 1L;

    // ================= CHANGE THESE =================
    private static final String TITLE = "FLOODWATCH";
    private static final String[] ITEMS = { "NEW GAME", "CONTINUE", "HOW TO PLAY", "QUIT" };
    private static final String[] HELP = {
            "Click the TV to open the cameras.",
            "Hold W or the button to hold the flood wall.",
            "Fix burst pipes and patch the broken window.",
            "Blackout or wall failure? Pan right, open the arrow menu and reboot.",
            "Survive until 6 AM, three nights in a row." };

    private static final double BG_FPS = 12; // playback speed of the background frames
    private static final int TITLE_X = 760, TITLE_Y = 170;
    private static final int MENU_X = 820, MENU_Y = 330, SPACING = 70;

    private static final SoundManager.Sound MUSIC = SoundManager.Sound.RAIN;
    private static final SoundManager.Sound MOVE = SoundManager.Sound.CAM_CHANGE;
    // ================================================

    private static final int W = 1280, H = 720; // same logical canvas as the game
    private static final int FRAME_INSET = 26;
    private final Rectangle backRect = new Rectangle(W / 2 - 110, 590, 220, 44);

    private final SoundManager sound = new SoundManager();
    private final StaticOverlay staticOverlay = new StaticOverlay();
    private final BufferedImage[] frames;
    private final IntConsumer onStart; // starts the game at a night number
    private final Timer timer;

    private int selected = 0;
    private boolean showingHelp = false;
    private double clock = 0;
    private long lastNanos = System.nanoTime();

    public MainMenu(IntConsumer onStart) {
        this.onStart = onStart;
        setPreferredSize(new Dimension(W, H));
        setBackground(Color.BLACK);
        UI.loadFont("font.ttf");
        frames = loadBackground();

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int i = itemAt(e.getPoint());
                if (i >= 0) select(i);
                setCursor(Cursor.getPredefinedCursor(
                        i >= 0 || showingHelp ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (showingHelp) {
                    showingHelp = false;
                    return;
                }
                int i = itemAt(e.getPoint());
                if (i >= 0) {
                    select(i);
                    activate();
                }
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);

        bindKey("UP", () -> select((selected + ITEMS.length - 1) % ITEMS.length));
        bindKey("DOWN", () -> select((selected + 1) % ITEMS.length));
        bindKey("ENTER", () -> {
            if (showingHelp) showingHelp = false;
            else activate();
        });
        bindKey("ESCAPE", () -> showingHelp = false);

        sound.play(MUSIC);
        timer = new Timer(16, e -> step());
        timer.start();
    }

    // ---------- Loading ----------
    private BufferedImage[] loadBackground() {
        List<BufferedImage> list = new ArrayList<BufferedImage>();
        for (int i = 0; i < 300; i++) {
            BufferedImage f = loadImage("menu" + i);
            if (f == null) break;
            list.add(f);
        }
        if (list.isEmpty()) {
            BufferedImage still = loadImage("menu");
            if (still != null) list.add(still);
        }
        System.out.println("Menu background frames: " + list.size());
        return list.toArray(new BufferedImage[0]);
    }

    private BufferedImage loadImage(String base) {
        for (String ext : new String[] { ".jpg", ".png", ".jpeg" }) {
            try (InputStream in = ResourceLoader.load(base + ext)) {
                if (in != null) return ImageIO.read(in);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        return null;
    }

    // ---------- Logic ----------
    private void step() {
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - lastNanos) / 1e9);
        lastNanos = now;
        clock += dt;
        staticOverlay.update(dt);
        repaint();
    }

    private void select(int i) {
        if (showingHelp || i == selected) return;
        selected = i;
        sound.play(MOVE);
    }

    /** Runs the highlighted item. The cases match the order of ITEMS. */
    private void activate() {
        if (!timer.isRunning()) return; // the menu has already been left
        switch (selected) {
            case 0: // NEW GAME (erases progress)
                SaveData.reset();
                start(1);
                break;
            case 1: // CONTINUE
                start(SaveData.getNight());
                break;
            case 2: // HOW TO PLAY
                showingHelp = true;
                break;
            case 3: // QUIT
                System.exit(0);
                break;
            default:
                break;
        }
    }

    private void start(int night) {
        timer.stop();
        sound.stopAll();
        onStart.accept(night);
    }

    private void bindKey(String key, Runnable r) {
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key), key);
        getActionMap().put(key, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                if (timer.isRunning()) r.run();
            }
        });
    }

    // ---------- Window scaling ----------
    private double scale() {
        double s = Math.min(getWidth() / (double) W, getHeight() / (double) H);
        return s > 0 ? s : 1;
    }

    /** Which menu item is under this window point, or -1. */
    private int itemAt(Point p) {
        if (showingHelp) return -1;
        double s = scale();
        int x = (int) ((p.x - (getWidth() - W * s) / 2) / s);
        int y = (int) ((p.y - (getHeight() - H * s) / 2) / s);
        for (int i = 0; i < ITEMS.length; i++) {
            if (new Rectangle(MENU_X - 70, MENU_Y + i * SPACING - 38, 420, 54).contains(x, y)) return i;
        }
        return -1;
    }

    // ---------- Drawing ----------
    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        double s = scale();
        g.translate((getWidth() - W * s) / 2, (getHeight() - H * s) / 2);
        g.scale(s, s);
        g.clipRect(0, 0, W, H);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        if (frames.length > 0) {
            g.drawImage(frames[(int) (clock * BG_FPS) % frames.length], 0, 0, W, H, null);
        } else {
            g.setPaint(new GradientPaint(0, 0, new Color(5, 10, 25), 0, H, new Color(20, 45, 70)));
            g.fillRect(0, 0, W, H);
        }
        UI.vignette(g, W, H, 170); // darkened edges, like the office
        staticOverlay.draw(g, W, H);
        UI.frameBorder(g, W, H, FRAME_INSET); // white frame, like the cameras

        if (showingHelp) drawHelp(g);
        else drawMenu(g);
        g.dispose();
    }

    private void drawMenu(Graphics2D g) {
        UI.text(g, TITLE, TITLE_X, TITLE_Y, 64, Color.WHITE);
        UI.text(g, "Night " + SaveData.getNight(), TITLE_X, TITLE_Y + 42, 24, new Color(150, 200, 255));
        for (int i = 0; i < ITEMS.length; i++) {
            int y = MENU_Y + i * SPACING;
            boolean on = i == selected;
            if (on) UI.text(g, ">>", MENU_X - 55, y, 32, Color.WHITE);
            UI.text(g, ITEMS[i], MENU_X, y, 32, on ? Color.WHITE : new Color(255, 255, 255, 110));
        }
    }

    private void drawHelp(Graphics2D g) {
        g.setColor(new Color(0, 0, 0, 200));
        g.fillRect(0, 0, W, H);
        UI.textCenter(g, "HOW TO PLAY", W / 2, 180, 44, Color.WHITE);
        for (int i = 0; i < HELP.length; i++) UI.textCenter(g, HELP[i], W / 2, 270 + i * 50, 24, Color.WHITE);
        UI.box(g, backRect, "BACK (ESC)"); // a click anywhere also goes back
    }
}
