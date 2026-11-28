/** CAM 5: the Basketball Court. */
public class BasketballCourtArea extends Area {
    private static final double FLOOD_RATE = 0.90; // % per second

    public BasketballCourtArea() {
        super("BASKETBALL COURT", "cam5.png");
    }

    @Override
    public double getBaseFloodRate() {
        return FLOOD_RATE;
    }
}
