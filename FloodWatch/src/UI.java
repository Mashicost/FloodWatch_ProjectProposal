import java.awt.*;
import java.awt.geom.Path2D;
import java.io.InputStream;

/**
 * Drawing helpers for the FNAF 3 inspired look:
 * pixel-ish text with a drop shadow, thin white outlined boxes, the lightning-bolt power readout with
 * usage bars, the vertical water tube, the right-edge arrow button and a white camera frame.
 *
 * Fonts: drop a .ttf at Resources/font.ttf and it is used everywhere automatically.
 * (Pixel fonts such as "Press Start 2P" or "VCR OSD Mono" look right; check each font's licence.)
 */
public final class UI {
    private static Font base = new Font(Font.MONOSPACED, Font.BOLD, 12);

    private UI() {
    }

    // ---------- Fonts ----------
    /** Load a custom font from the classpath. Silently keeps the default if it is missing. */
    public static void loadFont(String resourceName) {
        try (InputStream in = ResourceLoader.load(resourceName)) {
            if (in != null) {
                base = Font.createFont(Font.TRUETYPE_FONT, in);
                System.out.println("Loaded custom font " + resourceName);
            }
        } catch (Exception e) {
            System.out.println("Could not load font " + resourceName + ": " + e);
        }
    }

    public static Font font(float size) {
        return base.deriveFont(size);
    }

    // ---------- Text ----------
    public static void text(Graphics2D g, String s, int x, int y, float size, Color c) {
        g.setFont(font(size));
        g.setColor(new Color(0, 0, 0, 170));
        g.drawString(s, x + 2, y + 2); // drop shadow
        g.setColor(c);
        g.drawString(s, x, y);
    }

    public static int textWidth(Graphics2D g, String s, float size) {
        return g.getFontMetrics(font(size)).stringWidth(s);
    }

    public static void textRight(Graphics2D g, String s, int rightX, int y, float size, Color c) {
        text(g, s, rightX - textWidth(g, s, size), y, size, c);
    }

    public static void textCenter(Graphics2D g, String s, int centerX, int y, float size, Color c) {
        text(g, s, centerX - textWidth(g, s, size) / 2, y, size, c);
    }

    // ---------- Boxes / buttons ----------
    /** OVERLOADED: enabled button. */
    public static void box(Graphics2D g, Rectangle r, String label) {
        box(g, r, label, true);
    }

    /** OVERLOADED: button that can be greyed out (like the MUTE CALL button). */
    public static void box(Graphics2D g, Rectangle r, String label, boolean enabled) {
        g.setColor(new Color(0, 0, 0, enabled ? 175 : 120));
        g.fillRect(r.x, r.y, r.width, r.height);
        Color c = enabled ? Color.WHITE : new Color(255, 255, 255, 90);
        g.setColor(c);
        g.setStroke(new BasicStroke(2));
        g.drawRect(r.x, r.y, r.width, r.height);
        g.setStroke(new BasicStroke(1));
        float size = 18f;
        g.setFont(font(size));
        int ty = r.y + (r.height + g.getFontMetrics().getAscent() - g.getFontMetrics().getDescent()) / 2;
        textCenter(g, label, r.x + r.width / 2, ty, size, c);
    }

    /**
     * The tall rounded button with a chevron that sits on the right edge of the office.
     * alpha fades it in/out; tint colours the outline and chevron (white, or red when power is out).
     */
    public static void sideArrow(Graphics2D g, Rectangle r, float alpha, Color tint) {
        float a = Math.max(0f, Math.min(1f, alpha));
        g.setColor(new Color(0, 0, 0, (int) (90 * a)));
        g.fillRoundRect(r.x, r.y, r.width, r.height, 30, 30);
        g.setColor(new Color(tint.getRed(), tint.getGreen(), tint.getBlue(), (int) (255 * a)));
        g.setStroke(new BasicStroke(4));
        g.drawRoundRect(r.x, r.y, r.width, r.height, 30, 30);
        int cx = r.x + r.width / 2, cy = r.y + r.height / 2;
        g.setStroke(new BasicStroke(12, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
        g.drawPolyline(new int[] { cx - 11, cx + 11, cx - 11 }, new int[] { cy - 28, cy, cy + 28 }, 3);
        g.setStroke(new BasicStroke(1));
    }

    // ---------- Gauges ----------
    /** Green, green, yellow, then red - one bar per active device. */
    public static void usageBars(Graphics2D g, int x, int y, int count) {
        for (int i = 0; i < Math.min(count, 6); i++) {
            Color c = i < 2 ? new Color(30, 190, 40) : i == 2 ? new Color(235, 205, 20) : new Color(225, 35, 35);
            g.setColor(c);
            g.fillRect(x + i * 35, y, 32, 52);
        }
    }

    /** Yellow lightning bolt (about 25 x 42 px) used next to the power percentage. */
    public static void bolt(Graphics2D g, int x, int y) {
        Polygon p = new Polygon(new int[] { 15, 0, 10, 6, 25, 14, 21 }, new int[] { 0, 23, 23, 42, 15, 15, 0 }, 7);
        p.translate(x, y);
        g.setColor(new Color(255, 235, 60));
        g.fillPolygon(p);
    }

    /**
     * Vertical water gauge: white outlined tube with a wavy blue surface.
     * fraction is 0..1, phase animates the wave (pass a steadily growing number).
     */
    public static void waterTube(Graphics2D g, int x, int y, int w, int h, double fraction, double phase, Color fill) {
        int pad = 5, ix = x + pad, iy = y + pad, iw = w - 2 * pad, ih = h - 2 * pad;
        double f = Math.max(0, Math.min(1, fraction));
        g.setColor(new Color(0, 0, 0, 90));
        g.fillRect(x, y, w, h);
        if (f > 0) {
            double top = iy + ih * (1 - f);
            Path2D.Double water = new Path2D.Double();
            water.moveTo(ix, iy + ih);
            for (int px = 0; px <= iw; px += 2) {
                water.lineTo(ix + px, top + 3.5 * Math.sin(phase + px * 0.22));
            }
            water.lineTo(ix + iw, iy + ih);
            water.closePath();
            Shape oldClip = g.getClip();
            g.clipRect(ix, iy, iw, ih);
            g.setColor(fill);
            g.fill(water);
            g.setClip(oldClip);
        }
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(4));
        g.drawRect(x, y, w, h);
        g.setStroke(new BasicStroke(1));
    }

    // ---------- Screen effects ----------
    public static void frameBorder(Graphics2D g, int w, int h, int inset) {
        g.setColor(new Color(255, 255, 255, 230));
        g.setStroke(new BasicStroke(3));
        g.drawRect(inset, inset, w - 2 * inset, h - 2 * inset);
        g.setStroke(new BasicStroke(1));
    }

    public static void vignette(Graphics2D g, int w, int h, int edgeAlpha) {
        float radius = (float) Math.hypot(w, h) / 2f;
        g.setPaint(new RadialGradientPaint(new Point(w / 2, h / 2), radius, new float[] { 0.5f, 1f },
                new Color[] { new Color(0, 0, 0, 0), new Color(0, 0, 0, edgeAlpha) }));
        g.fillRect(0, 0, w, h);
    }
}