package dev.lapidary.duel;

/**
 * An effect waiting for the current player's decision.
 *
 * @param color for {@link Kind#TAKE_MATCHING}, the colour to take; {@code null} otherwise
 */
public record Pending(Kind kind, Token color) {

    public enum Kind {
        /** Take a token of a card's colour from the board (jewel card ability). */
        TAKE_MATCHING,
        /** Take a non-gold token from the opponent. */
        STEAL,
        /** Take one of the available royals (third or sixth crown). */
        ROYAL,
        /** Reserve any card without taking gold (royal). */
        RESERVE_ANY,
        /** Take a gold token from the board (royal). */
        TAKE_GOLD,
        /** Take a counterfeiter for free (royal). */
        TAKE_COUNTERFEITER,
        /** Take up to four tokens of one kind (royal). */
        TAKE_FOUR,
        /** Take up to three tokens of any kinds but gold (royal). */
        TAKE_THREE
    }

    public static Pending of(Kind kind) {
        return new Pending(kind, null);
    }
}
