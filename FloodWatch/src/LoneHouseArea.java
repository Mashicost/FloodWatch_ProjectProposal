/** CAM 1: LoneHouse. */
public class LoneHouseArea extends Area {
    private static final double FLOOD_RATE = 0.70; // % per second

    public LoneHouseArea() {
        super("GREEN HOUSE", "cam1.png");
    }

    @Override
    public double getBaseFloodRate() {
        return FLOOD_RATE;
    }
}
