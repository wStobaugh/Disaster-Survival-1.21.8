package disastersimulator.disaster;

/** Functional interface: called every server tick while the disaster is active. */
@FunctionalInterface
public interface DisasterHeartbeat {
    void run(DisasterContext ctx) throws Exception;
}
