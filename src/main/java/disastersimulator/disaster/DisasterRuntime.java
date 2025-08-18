package disastersimulator.disaster;

import disastersimulator.DisasterSimulator;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Runtime that can run multiple disasters in parallel. */
public final class DisasterRuntime {
    // CopyOnWriteArrayList = safe iteration while others add/remove
    private static final List<Disaster> ACTIVES = new CopyOnWriteArrayList<>();

    private DisasterRuntime() {}

    /** Start a new disaster alongside any others already running. */
    public static void start(Disaster disaster, DisasterContext ctx) {
        ACTIVES.add(disaster);
        try {
            disaster.getStartFunction().run(ctx);
        } catch (Exception e) {
            DisasterSimulator.LOGGER.error("[{}] Disaster start failed for {}",
                    DisasterSimulator.MOD_ID, disaster.getName(), e);
        }
    }

    /** Heartbeat all active disasters each tick. */
    public static void heartbeat(DisasterContext ctx) {
        for (Disaster d : ACTIVES) {
            try {
                d.getHeartbeatFunction().run(ctx);
            } catch (Exception e) {
                DisasterSimulator.LOGGER.error("[{}] Disaster heartbeat error for {}",
                        DisasterSimulator.MOD_ID, d.getName(), e);
            }
        }
    }

    /** Stop a specific instance (if a disaster keeps a handle to itself). */
    public static void stop(Disaster disaster) {
        ACTIVES.remove(disaster);
    }

    /** Stop by name (useful for commands/debug). Returns how many were removed. */
    public static int stopByName(String name) {
        int removed = 0;
        for (Disaster d : ACTIVES) {
            if (d.getName().equalsIgnoreCase(name)) {
                if (ACTIVES.remove(d)) removed++;
            }
        }
        return removed;
    }

    /** Stop everything. */
    public static void stopAll() {
        ACTIVES.clear();
    }

    /** Read-only snapshot of current actives (for UI/debug). */
    public static List<Disaster> getActives() {
        return List.copyOf(ACTIVES);
    }

    /** Legacy API — returns the first active if any (kept so old code compiles). */
    @Deprecated
    public static Disaster getActive() {
        return ACTIVES.isEmpty() ? null : ACTIVES.get(0);
    }
}
