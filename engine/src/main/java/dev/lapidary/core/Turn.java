package dev.lapidary.core;

import java.util.Objects;

/**
 * Everything a player decides on a turn: the action, an optional conquest, the tokens returned
 * to get back down to the hand limit, which patron visits and which trading post is gained when
 * several qualify.
 *
 * @param conquest a card bought after the action with the Strongholds conquest power, or
 *                 {@code null}
 * @param discards tokens returned to the bank; must be exactly the excess over the hand limit
 * @param patronId the chosen patron, or {@link #NO_PATRON} to let the first eligible one visit
 * @param post     the trading post gained, or {@code null} for the first one that qualifies
 */
public record Turn(Action action, Action.BuyCard conquest, TokenSet discards, int patronId, TradingPost post) {

    public static final int NO_PATRON = -1;

    public Turn {
        Objects.requireNonNull(action);
        Objects.requireNonNull(discards);
    }

    public Turn(Action action, TokenSet discards, int patronId) {
        this(action, null, discards, patronId, null);
    }

    public static Turn of(Action action) {
        return new Turn(action, TokenSet.EMPTY, NO_PATRON);
    }
}
