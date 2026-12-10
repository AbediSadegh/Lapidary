package dev.lapidary.assistant;

import java.io.Serial;
import java.util.Objects;

/** The model could not answer; the message says why, in words for the player. */
public final class AssistantException extends Exception {

    @Serial
    private static final long serialVersionUID = 1L;

    /** What went wrong, for deciding what the player can do about it. */
    public enum Kind {
        /** No API key was given and the environment provides no credentials. */
        NO_CREDENTIALS,
        /** The key was refused, or may not use the chosen model. */
        NOT_ALLOWED,
        /** Too many requests or a busy service: trying again later may work. */
        BUSY,
        /** Claude could not be reached. */
        OFFLINE,
        /** The model declined to answer. */
        DECLINED,
        /** Anything else. */
        FAILED
    }

    private final Kind kind;

    public AssistantException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = Objects.requireNonNull(kind);
    }

    public Kind kind() {
        return kind;
    }
}
