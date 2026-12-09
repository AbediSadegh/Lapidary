package dev.lapidary.server.game;

import java.io.Serial;

/** The server already holds as many games as it is configured to. */
public final class ServerFullException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public ServerFullException() {
        super("The server is full. Try again when a game has finished.");
    }
}
