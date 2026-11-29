import java.util.Random;

/** A pipe bursts in the office. The flood wall loses pressure until it is fixed from the booth. */
public class PipeBurstHazard extends Hazard {
	public PipeBurstHazard(double chancePerSecond) {
		super(chancePerSecond);
	}

	@Override
	public boolean canTrigger(FloodEngine engine) {
		return !engine.isPipeBurst();
	}

	@Override
	public String trigger(FloodEngine engine, Random rng) {
		engine.burstPipe();
		return "OFFICE PIPE BURST - FLOOD WALL HAS NO PRESSURE";
	}
}
