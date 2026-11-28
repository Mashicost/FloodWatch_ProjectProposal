/** CAM 2: the Rubble Lot. */
public class RubbleLotArea extends Area {
    private static final double FLOOD_RATE = 0.75; // % per second

    public RubbleLotArea() {
        super("RUBBLE LOT", "cam2.png");
    }

    @Override
    public double getBaseFloodRate() {
        return FLOOD_RATE;
    }
}
