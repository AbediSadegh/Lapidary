package dev.lapidary.core;

/**
 * Optional modules for the classic game. Each can be played on its own or combined with the
 * others; two boxes ship two modules each.
 */
public enum Expansion {

    /** City tiles replace the patrons and decide the end and the winner of the game. */
    CITIES("Cities", Box.SILK_ROAD),
    /** Tiles that grant a lasting power once a player owns enough cards of certain colours. */
    TRADING_POSTS("Trading Posts", Box.SILK_ROAD),
    /** A second row of cards per level with special effects. */
    ORIENT("The Orient", Box.SUN_NEVER_SETS),
    /** Markers that lock face-up cards for their owner and can conquer them. */
    STRONGHOLDS("Strongholds", Box.SUN_NEVER_SETS);

    /** The expansion box a module comes in. */
    public enum Box {
        SILK_ROAD("Silk Road"),
        SUN_NEVER_SETS("Sun Never Sets");

        private final String displayName;

        Box(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }

    private final String displayName;
    private final Box box;

    Expansion(String displayName, Box box) {
        this.displayName = displayName;
        this.box = box;
    }

    public String displayName() {
        return displayName;
    }

    public Box box() {
        return box;
    }
}
