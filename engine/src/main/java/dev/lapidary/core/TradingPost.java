package dev.lapidary.core;

/**
 * The five trading posts (Trading Posts module). A player who owns the required card bonuses
 * at the end of a turn gains one post they lack, and keeps its power for the rest of the game.
 */
public enum TradingPost {

    /** After buying a card, take one non-gold token, even one just spent. */
    COUNTING_HOUSE("Counting House", TokenSet.of(1, 0, 0, 3, 0),
            "After each purchase, take 1 gem token of any colour (not gold)."),
    /** Reserving from a deck draws two cards; keep one and put the other at the bottom. */
    SCOUTS("Scouts", TokenSet.of(0, 0, 0, 0, 3),
            "When reserving from a deck, draw 2 cards, keep 1 and put the other at the bottom."),
    /** After taking two gems of one colour, take one of another colour. */
    MARKET("Market", TokenSet.of(2, 0, 0, 0, 0),
            "After taking 2 gems of one colour, also take 1 gem of another colour."),
    /** Each gold spent pays for two gems of one colour. */
    MINT("Mint", TokenSet.of(0, 3, 0, 0, 1),
            "Each gold you spend counts as 2 gems of the same colour."),
    /** One prestige point per trading post owned, this one included. */
    EMBASSY("Embassy", TokenSet.of(0, 0, 5, 0, 0),
            "1 prestige point for each trading post you own, this one included.");

    private final String displayName;
    private final TokenSet requirement;
    private final String power;

    TradingPost(String displayName, TokenSet requirement, String power) {
        this.displayName = displayName;
        this.requirement = requirement;
        this.power = power;
    }

    public String displayName() {
        return displayName;
    }

    /** Card bonuses needed to gain the post. */
    public TokenSet requirement() {
        return requirement;
    }

    public String power() {
        return power;
    }
}
