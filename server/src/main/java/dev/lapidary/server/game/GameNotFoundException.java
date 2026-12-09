package dev.lapidary.server.game;

import java.io.Serial;

/** No game has the code asked for: it never existed, or it has ended and been removed. */
public final class GameNotFoundException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public GameNotFoundException(String code) {
        super("There is no game with the code " + code + ".");
    }
}
