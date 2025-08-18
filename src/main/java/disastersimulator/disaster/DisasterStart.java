package disastersimulator.disaster;

/** Functional interface: called once when a disaster begins. */
@FunctionalInterface
public interface DisasterStart {
    void run(DisasterContext ctx) throws Exception;
}
