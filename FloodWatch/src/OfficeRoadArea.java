/** CAM 4: the Office Road. */
public class OfficeRoadArea extends Area {
    private static final double FLOOD_RATE = 0.55; // % per second

    public OfficeRoadArea() {
        super("OFFICE ROAD", "cam4.png");
    }

    @Override
    public double getBaseFloodRate() {
        return FLOOD_RATE;
    }
}
