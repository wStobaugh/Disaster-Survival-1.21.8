package disastersimulator.disaster;

import java.util.Objects;

/**
 * Disaster definition:
 *  - name: human-readable title
 *  - description: shown in UI / help
 *  - startFunction: called once when the disaster begins
 *  - heartbeatFunction: called every server tick while active
 */
public final class Disaster {
    private final String name;
    private final String description;
    private final DisasterStart startFunction;
    private final DisasterHeartbeat heartbeatFunction;

    public Disaster(String name,
                    String description,
                    DisasterStart startFunction,
                    DisasterHeartbeat heartbeatFunction) {
        this.name = Objects.requireNonNull(name, "name");
        this.description = Objects.requireNonNull(description, "description");
        this.startFunction = Objects.requireNonNull(startFunction, "startFunction");
        this.heartbeatFunction = Objects.requireNonNull(heartbeatFunction, "heartbeatFunction");
    }

    public String getName() { return name; }
    public String getDescription() { return description; }
    public DisasterStart getStartFunction() { return startFunction; }
    public DisasterHeartbeat getHeartbeatFunction() { return heartbeatFunction; }

    /** Builder-style convenience factory. */
    public static Disaster of(String name, String description,
                              DisasterStart start, DisasterHeartbeat heartbeat) {
        return new Disaster(name, description, start, heartbeat);
    }
}
