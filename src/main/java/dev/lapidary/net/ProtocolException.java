package dev.lapidary.net;

import java.io.Serial;

/** A peer sent something that does not follow {@link Protocol}. */
public final class ProtocolException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public ProtocolException(String message) {
        super(message);
    }
}
