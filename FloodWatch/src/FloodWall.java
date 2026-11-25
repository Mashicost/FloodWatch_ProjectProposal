/**
 * The player's flood wall. It is a HOLD-to-use device with a recharge, not a toggle.
 *
 *  - While held it removes REDUCTION % of flood from the watched area every TICK_INTERVAL seconds.
 *  - One activation can last at most MAX_HOLD seconds (10 s / 1.5 s = 6 ticks = up to 12 %).
 *  - Letting go early OR hitting the max hold starts a fixed COOLDOWN (15 s). The cooldown is the
 *    same either way, so tapping the button repeatedly gains nothing.
 *  - After an activation the area stays paused for PAUSE_AFTER seconds before flooding resumes.
 *  - It drains power while held (the drain itself is applied by Office/FloodEngine).
 *
 * ENCAPSULATION: all timers are private; FloodEngine only uses start()/release()/update().
 */
public class FloodWall {
    public static final double MAX_HOLD = 10.0; // seconds per activation
    public static final double TICK_INTERVAL = 1.5; // seconds between reductions
    public static final double REDUCTION = 2.0; // % of flood removed per tick
    public static final double COOLDOWN = 15.0; // seconds before it can be used again
    public static final double PAUSE_AFTER = 3.0; // seconds the area stays paused after use

    private boolean active = false;
    private double heldTime = 0;
    private double tickClock = 0;
    private double cooldownLeft = 0;
    private int pendingTicks = 0;

    public boolean isActive() {
        return active;
    }

    public boolean isReady() {
        return !active && cooldownLeft <= 0;
    }

    public double getHoldLeft() {
        return active ? Math.max(0, MAX_HOLD - heldTime) : 0;
    }

    public double getCooldownLeft() {
        return cooldownLeft;
    }

    /** Begin an activation. Fails if it is already held or still recharging. */
    public boolean start() {
        if (!isReady()) return false;
        active = true;
        heldTime = 0;
        tickClock = 0;
        pendingTicks = 0;
        return true;
    }

    /** End the activation (early release, or forced) and start the fixed cooldown. */
    public boolean release() {
        if (!active) return false;
        active = false;
        cooldownLeft = COOLDOWN;
        return true;
    }

    /** Advance time. Hitting MAX_HOLD releases automatically. */
    public void update(double dt) {
        if (active) {
            heldTime += dt;
            tickClock += dt;
            while (tickClock >= TICK_INTERVAL) {
                tickClock -= TICK_INTERVAL;
                pendingTicks++;
            }
            if (heldTime >= MAX_HOLD) release();
        } else if (cooldownLeft > 0) {
            cooldownLeft = Math.max(0, cooldownLeft - dt);
        }
    }

    /** How many reduction ticks fired since the last call (then resets to 0). */
    public int consumeTicks() {
        int n = pendingTicks;
        pendingTicks = 0;
        return n;
    }
}