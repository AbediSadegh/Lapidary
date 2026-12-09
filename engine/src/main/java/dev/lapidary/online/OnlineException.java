package dev.lapidary.online;

import java.io.IOException;
import java.io.Serial;

/** The server answered, but with an error; the message is the server's explanation. */
public final class OnlineException extends IOException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final int status;

    public OnlineException(int status, String message) {
        super(message);
        this.status = status;
    }

    /** The HTTP status code, such as 404 for a game that does not exist. */
    public int status() {
        return status;
    }
}
