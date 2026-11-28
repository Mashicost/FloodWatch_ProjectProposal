import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * Developer panel for testing, toggled in game with F3 or the ` key.
 * Set ENABLED to false before handing the game in.
 * It changes the game only through FloodEngine's dev...() methods.
 */
public class DevTools {
    public static final boolean ENABLED = true;

    private static final int X = 34, Y = 190, WIDTH = 520, COLS = 3;
    private static final int BW = 164, BH = 26, GAP = 5;
    private static final int[] SPEEDS = { 0, 1, 2, 5, 10 }; // 0 = paused

    /** One clickable button: its label and "lit" state are re-read every frame. */
    private static final class Button {
        final Supplier<String> label;
        final BooleanSupplier lit;
        final Runnable action;
        final Rectangle rect;

        Button(Supplier<String> label, BooleanSupplier lit, Runnable action, Rectangle rect) {
            this.label = label;
            this.lit = lit;
            this.action = action;
            this.rect = rect;
        }
    }

    private final List<Button> buttons = new ArrayList<Button>();
    private final Supplier<FloodEngine> game; // a supplier, because loading a night replaces the engine
    private final Rectangle bounds;
    private boolean open = false;
    private int speedIndex = 1;
    private int target = 2; // camera index the area buttons act on (starts at the river)

    public DevTools(Supplier<FloodEngine> game, IntConsumer loadNight) {
        this.game = game;

        add(() -> "< PREV NIGHT", () -> loadNight.accept(g().getNight() - 1));
        add(() -> "RESTART NIGHT", () -> loadNight.accept(g().getNight()));
        add(() -> "NEXT NIGHT >", () -> loadNight.accept(g().getNight() + 1));

        add(() -> "SKIP 1 HOUR", () -> g().devSkipHour());
        add(() -> "WIN NIGHT", () -> g().devWin());
        add(() -> "LOSE NIGHT", () -> g().devLose());

        add(() -> getSpeed() == 0 ? "SPEED: PAUSED" : "SPEED: x" + getSpeed(), () -> getSpeed() != 1,
                () -> speedIndex = (speedIndex + 1) % SPEEDS.length);
        add(() -> "FREEZE FLOOD", () -> g().isDevFloodFrozen(), () -> g().devToggleFloodFrozen());
        add(() -> "NO HAZARDS", () -> g().isDevNoHazards(), () -> g().devToggleHazards());

        add(() -> "INFINITE POWER", () -> g().isDevInfinitePower(), () -> g().devToggleInfinitePower());
        add(() -> "BLACKOUT", () -> g().isBlackout(), () -> g().devToggleBlackout());
        add(() -> "BREAK WINDOW", () -> g().isWindowBroken(), () -> g().setWindowBroken(!g().isWindowBroken()));

        add(() -> "BREAK WALLS", () -> g().areWallsFailed(), () -> g().devBreakWalls());
        add(() -> "REPAIR WALLS", () -> g().devRepairWalls());
        add(() -> "RESET SAVE", () -> SaveData.reset());

        add(() -> "TARGET: CAM " + (target + 1), () -> target = (target + 1) % g().getAreaCount());
        add(() -> "WATER +25%", () -> g().devChangeWater(target, 25));
        add(() -> "WATER -25%", () -> g().devChangeWater(target, -25));

        add(() -> "BURST PIPE", () -> g().getArea(target).isPipeBurst(), () -> g().devTogglePipe(target));

        int rows = (buttons.size() + COLS - 1) / COLS;
        bounds = new Rectangle(X, Y, WIDTH, 36 + rows * (BH + GAP) + 58);
    }

    private FloodEngine g() {
        return game.get();
    }

    /** OVERLOADED: a plain button. */
    private void add(Supplier<String> label, Runnable action) {
        add(label, () -> false, action);
    }

    /** OVERLOADED: a button that is highlighted while "lit" is true. */
    private void add(Supplier<String> label, BooleanSupplier lit, Runnable action) {
        int i = buttons.size();
        Rectangle r = new Rectangle(X + 8 + (i % COLS) * (BW + GAP), Y + 36 + (i / COLS) * (BH + GAP), BW, BH);
        buttons.add(new Button(label, lit, action, r));
    }

    public void toggle() {
        if (ENABLED) open = !open;
    }

    /** How many times faster than normal the game should run (0 = paused). */
    public int getSpeed() {
        return SPEEDS[speedIndex];
    }

    /** True if the open panel covers this point, so the game underneath should ignore the mouse. */
    public boolean covers(int x, int y) {
        return open && bounds.contains(x, y);
    }

    public boolean overButton(int x, int y) {
        if (!open) return false;
        for (Button b : buttons) if (b.rect.contains(x, y)) return true;
        return false;
    }

    /** Returns true if the click landed on the panel and was used up. */
    public boolean click(int x, int y) {
        if (!covers(x, y)) return false;
        for (Button b : buttons) {
            if (b.rect.contains(x, y)) {
                b.action.run();
                break;
            }
        }
        return true;
    }

    public void draw(Graphics2D g) {
        if (!ENABLED) return;
        FloodEngine e = g();
        if (!open) { // remind the tester that something is still switched on
            if (getSpeed() != 1 || e.isDevFloodFrozen() || e.isDevNoHazards() || e.isDevInfinitePower()) {
                UI.text(g, "DEV CHEATS ON (F3)", 54, 215, 16, Color.YELLOW);
            }
            return;
        }
        g.setColor(new Color(0, 0, 0, 215));
        g.fill(bounds);
        g.setColor(Color.YELLOW);
        g.draw(bounds);
        UI.text(g, "DEVTOOLS  (F3 to close)", X + 10, Y + 24, 16, Color.YELLOW);

        for (Button b : buttons) {
            boolean lit = b.lit.getAsBoolean();
            g.setColor(lit ? Color.YELLOW : new Color(60, 60, 60));
            g.fill(b.rect);
            g.setColor(Color.WHITE);
            g.draw(b.rect);
            UI.textCenter(g, b.label.get(), (int) b.rect.getCenterX(), b.rect.y + 18, 13, lit ? Color.BLACK : Color.WHITE);
        }

        int ty = bounds.y + bounds.height - 40;
        UI.text(g, String.format("night %d   time %.0f/%.0fs   power %.0f%%   wall health %.0f", e.getNight(),
                e.getElapsed(), FloodEngine.NIGHT_SECONDS, e.getPower(), e.getWallHealth()), X + 10, ty, 12, Color.WHITE);
        Area a = e.getArea(target);
        UI.text(g, String.format("target %s: %.1f%%   base %.2f%%/s   %s", a.getName(), a.getLevel(),
                        a.getBaseFloodRate(), a.isFlooded() ? "flooded" : a.isActive() || a.isPipeBurst() ? "rising" : "dry"),
                X + 10, ty + 20, 12, Color.WHITE);
    }
}
