package dev.lapidary.duel;

import dev.lapidary.core.Gem;

import java.util.List;

/** The token kinds of the duel: five gem colours, pearls, gold and (Counterfeiters) glassware. */
public enum Token {
    WHITE("Diamond", 'w', Gem.WHITE),
    BLUE("Sapphire", 'b', Gem.BLUE),
    GREEN("Emerald", 'g', Gem.GREEN),
    RED("Ruby", 'r', Gem.RED),
    BLACK("Onyx", 'k', Gem.BLACK),
    PEARL("Pearl", 'p', null),
    GOLD("Gold", 'o', Gem.GOLD),
    GLASS("Glassware", 'x', null);

    /** The five gem colours: card colours, bonuses and most costs. */
    public static final List<Token> COLORS = List.of(WHITE, BLUE, GREEN, RED, BLACK);

    private final String displayName;
    private final char code;
    private final Gem gem;

    Token(String displayName, char code, Gem gem) {
        this.displayName = displayName;
        this.code = code;
        this.gem = gem;
    }

    public String displayName() {
        return displayName;
    }

    public char code() {
        return code;
    }

    /** The matching classic gem for drawing, or {@code null} for pearls and glassware. */
    public Gem gem() {
        return gem;
    }

    public boolean isColor() {
        return ordinal() < 5;
    }

    public static Token of(Gem gem) {
        return gem == Gem.GOLD ? GOLD : values()[gem.ordinal()];
    }

    public static Token fromCode(char code) {
        for (Token t : values()) {
            if (t.code == code) {
                return t;
            }
        }
        throw new IllegalArgumentException("Unknown token code: " + code);
    }
}
