package disastersimulator.disaster;

import disastersimulator.disaster.types.*;
import net.minecraft.util.Identifier;

import java.util.*;
import java.util.function.Supplier;

/** Metadata for "cards" + factory to build the runtime Disaster. */
public final class DisasterRegistry {
    public static final class Card {
        public final String id;
        public final String name;
        public final String description;
        public final boolean oneTime;                 // true → hide after chosen once per round
        public final Identifier texture;              // card image (assets/.../textures/gui/cards/*.png)
        public final Supplier<Disaster> factory;

        public Card(String id, String name, String description, boolean oneTime,
                    String texPath, Supplier<Disaster> factory) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.oneTime = oneTime;
            this.texture = Identifier.of("disastersimulator", texPath);
            this.factory = factory;
        }
    }

    private static final Map<String, Card> BY_ID = new LinkedHashMap<>();
    private static final List<Card> ALL = new ArrayList<>();

    static {
        // NOTE: add a 256x160 (or similar) texture under assets/disastersimulator/textures/gui/cards/<file>.png
        register(new Card(
                "rising_lava",
                "Rising Lava",
                "A lava layer at the lowest surface rises 1 block every 3s for 25 steps.",
                true,  "textures/gui/cards/rising_lava.png",
                RisingLavaDisaster::create
        ));
        register(new Card(
                "acid_rain",
                "Acid Rain",
                "Green corrosive rain hurts players and erodes exposed surfaces.",
                false, "textures/gui/cards/acid_rain.png",
                AcidRainDisaster::create
        ));
        register(new Card(
                "flash_freeze",
                "Flash Freeze",
                "Whiteout blizzard—move or find heat or the cold will kill you.",
                false, "textures/gui/cards/flash_freeze.png",
                FlashFreezeDisaster::create
        ));
        register(new Card(
                "giant_asteroid",
                "Giant Asteroid",
                "A massive rock scorches the surface into magma and lava.",
                false, "textures/gui/cards/giant_asteroid.png",
                GiantAsteroidDisaster::create
        ));
    }

    private static void register(Card c) { BY_ID.put(c.id, c); ALL.add(c); }

    public static Card get(String id) { return BY_ID.get(id); }

    /** Random N unique cards, filtering out one-timers listed in usedOneTimeIds. */
    public static List<Card> pickOptions(Set<String> usedOneTimeIds, int count, Random rng) {
        List<Card> pool = new ArrayList<>();
        for (Card c : ALL) {
            if (c.oneTime && usedOneTimeIds.contains(c.id)) continue;
            pool.add(c);
        }
        if (pool.isEmpty()) {
            // fall back to repeatables if somehow everything filtered
            for (Card c : ALL) if (!c.oneTime) pool.add(c);
        }
        Collections.shuffle(pool, rng);
        if (pool.size() > count) pool = pool.subList(0, count);
        return pool;
    }

    /** Convenience: immutable list of all registered (debug/UI). */
    public static List<Card> all() { return Collections.unmodifiableList(ALL); }
}
