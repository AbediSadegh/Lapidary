package dev.lapidary.session;

import java.util.List;

/**
 * A game in progress as seen by one machine. Implementations are thread-safe.
 *
 * @param <S> the game state
 * @param <M> a move
 */
public interface GameSession<S, M> extends AutoCloseable {

    Ruleset<S, M> ruleset();

    S state();

    List<Seat> seats();

    /** True when a person on this machine is expected to make the next move. */
    boolean awaitingLocalTurn();

    /**
     * The seat whose private information (face-down reserved cards) this machine may show. In a
     * hot-seat game that is the local person whose turn it is, or was most recently.
     */
    int viewerSeat();

    /** Plays the next move for the local person whose turn it is. */
    void submit(M move);

    void sendChat(String text);

    void addListener(SessionListener<S, M> listener);

    void removeListener(SessionListener<S, M> listener);

    /** Leaves the game and releases threads and connections. */
    @Override
    void close();
}
