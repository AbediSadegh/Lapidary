package dev.lapidary.core;

import java.util.List;

/** The six token kinds. The first five are coloured gems; {@link #GOLD} is the wild token. */
public enum Gem {
    WHITE("Diamond", 'w'),
    BLUE("Sapphire", 'b'),
    GREEN("Emerald", 'g'),
    RED("Ruby", 'r'),
    BLACK("Onyx", 'k'),
    GOLD("Gold", 'o');

    /** The five coloured gems, which can be bonuses, costs and normal takes. */
    public static final List<Gem> COLORS = List.of(WHITE, BLUE, GREEN, RED, BLACK);

    private final String displayName;
    private final char code;

    Gem(String displayName, char code) {
        this.displayName = displayName;
        this.code = code;
    }

    public String displayName() {
        return displayName;
    }

    /** Single-letter code used in the network protocol. */
    public char code() {
        return code;
    }

    public boolean isColor() {
        return this != GOLD;
    }

    public static Gem fromCode(char code) {
        for (Gem gem : values()) {
            if (gem.code == code) {
                return gem;
            }
        }
        throw new IllegalArgumentException("Unknown gem code: " + code);
    }
}
