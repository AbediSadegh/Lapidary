package dev.lapidary.session;

import java.util.List;

/**
 * Receives session events. Methods may be called from any thread; user interfaces must hand
 * them over to their own thread.
 *
 * @param <S> the game state
 * @param <M> a move
 */
public interface SessionListener<S, M> {

    /** Play has begun: from now on moves can be submitted. */
    default void started(S state) {
    }

    /** A move was played and accepted. {@code log} describes it for people. */
    default void turnPlayed(S before, M move, S after, List<String> log) {
    }

    /** A chat line or a system notice. {@code from} is empty for system notices. */
    default void message(String from, String text) {
    }

    /** A line of live commentary on the game, from an online server's commentator. */
    default void commented(String text) {
    }

    /** A move submitted from this machine was rejected. */
    default void turnRejected(String reason) {
    }

    /** The seat list changed, for example because a network player left and an AI took over. */
    default void seatsChanged(List<Seat> seats) {
    }

    /** The session can no longer continue. */
    default void disconnected(String reason) {
    }
}
