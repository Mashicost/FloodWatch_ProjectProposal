/** CAM 3: the River. The flood begins here and spreads when it overflows. */
public class RiverArea extends Area {
    private static final double FLOOD_RATE = 0.85; // % per second

    public RiverArea() {
        super("RIVER", "cam3.png");
    }

    @Override
    public double getBaseFloodRate() {
        return FLOOD_RATE;
    }

    @Override
    public boolean isFloodSource() {
        return true;
    }
}
