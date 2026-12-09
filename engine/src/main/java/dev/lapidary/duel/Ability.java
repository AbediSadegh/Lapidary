package dev.lapidary.duel;

/** The effect a jewel card resolves when it is acquired. */
public enum Ability {
    NONE(""),
    /** Take another turn after this one. */
    EXTRA_TURN("Take another turn after this one."),
    /** Copies the colour of a bonus the player owns; needs one. */
    JOKER("Takes the colour of one of your bonuses. You need a card with a bonus to buy it."),
    /** Take a token of the card's colour from the board. */
    TAKE_TOKEN("Take 1 token of this card's colour from the board."),
    /** Take a privilege. */
    PRIVILEGE("Take 1 privilege."),
    /** Take a token from the opponent. */
    STEAL("Take 1 non-gold token from your opponent.");

    private final String text;

    Ability(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }
}
