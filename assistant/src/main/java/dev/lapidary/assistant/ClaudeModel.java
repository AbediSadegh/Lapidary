package dev.lapidary.assistant;

import java.util.Arrays;
import java.util.Optional;

/** The Claude models a player or a server may choose; Claude Opus 5.5 unless they choose otherwise. */
public enum ClaudeModel {
    OPUS("claude-opus-5-5", "Claude Opus 5.5", "The most capable", true),
    SONNET("claude-sonnet-5-5", "Claude Sonnet 5.5", "Fast and capable", true),
    HAIKU("claude-haiku-5-5", "Claude Haiku 5.5", "The fastest and least costly", false);

    public static final ClaudeModel DEFAULT = OPUS;

    private final String id;
    private final String label;
    private final String note;
    private final boolean refusalFallbacks;

    ClaudeModel(String id, String label, String note, boolean refusalFallbacks) {
        this.id = id;
        this.label = label;
        this.note = note;
        this.refusalFallbacks = refusalFallbacks;
    }

    /** The model id the API knows it by. */
    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    /** A few words on when to choose it. */
    public String note() {
        return note;
    }

    /**
     * Whether the API may answer with another model when this one declines a request. Claude
     * Haiku 5.5 has no such fallback.
     */
    boolean refusalFallbacks() {
        return refusalFallbacks;
    }

    /** The model with this API id, if it is one of these. */
    public static Optional<ClaudeModel> byId(String id) {
        return Arrays.stream(values()).filter(model -> model.id.equals(id)).findFirst();
    }
}
