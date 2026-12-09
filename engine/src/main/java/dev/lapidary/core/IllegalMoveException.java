package dev.lapidary.core;

import java.io.Serial;

/** Thrown when a turn breaks the rules. The message is suitable to show to a player. */
public final class IllegalMoveException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public IllegalMoveException(String message) {
        super(message);
    }
}
