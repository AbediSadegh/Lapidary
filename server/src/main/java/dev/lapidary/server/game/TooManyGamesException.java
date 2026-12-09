package dev.lapidary.server.game;

import java.io.Serial;

/** One client already has as many games open as it may; see {@code lapidary.max-games-per-client}. */
public final class TooManyGamesException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public TooManyGamesException(int limit) {
        super("You already have " + limit + (limit == 1 ? " game" : " games")
                + " open on this server. Finish or leave one first.");
    }
}
