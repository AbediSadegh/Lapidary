package dev.lapidary.server.game;

/**
 * A person's connection to a game, as the game sees it. Implementations queue what they send, so
 * neither method blocks.
 */
public interface Peer {

    /** Sends one {@link dev.lapidary.net.Protocol} line. */
    void send(String line);

    /** Sends everything already queued, then closes the connection. */
    void close(String reason);
}
