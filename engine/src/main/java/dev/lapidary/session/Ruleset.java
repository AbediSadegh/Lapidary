package dev.lapidary.session;

import dev.lapidary.ai.Difficulty;

import java.util.List;

/**
 * Everything a session needs to know about one game: how to deal it, apply moves, describe them,
 * send them over the network and play them as a computer.
 *
 * <p>A move is whatever one decision of the current player is: a whole turn in the classic game,
 * one step of a turn in the duel. Rulesets are pure: states are immutable and the same moves
 * applied to the same initial state always give the same result.
 *
 * @param <S> the immutable game state
 * @param <M> a move
 */
public interface Ruleset<S, M> {

    GameMode mode();

    S newGame(List<String> names, long seed);

    /** @throws dev.lapidary.core.IllegalMoveException if the move breaks the rules */
    S apply(S state, M move);

    /** The seat expected to make the next move. */
    int currentPlayer(S state);

    /** Grows with every move applied; identifies a position. */
    int moveCount(S state);

    boolean isGameOver(S state);

    /** Winning seats once the game is over; several when they share the victory. */
    List<Integer> winners(S state);

    /** The prestige a seat has scored. */
    int points(S state, int seat);

    /** How long the game has lasted: rounds begun in the classic game, turns completed in the duel. */
    int length(S state);

    /** Where the game stands, for people: "Round 9" or "Turn 41". */
    String progress(S state);

    /** Lines for the game log. */
    List<String> describe(S before, M move, S after);

    /** Text without spaces or line breaks. */
    String encode(M move);

    /** @throws IllegalArgumentException if the text is not a move */
    M decode(String text);

    Bot<S, M> bot(Difficulty difficulty, long seed);

    /** A computer player. */
    @FunctionalInterface
    interface Bot<S, M> {
        M choose(S state);
    }
}
