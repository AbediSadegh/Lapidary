package dev.lapidary.session;

import dev.lapidary.ai.Difficulty;

import java.util.Objects;

/**
 * One seat at the table.
 *
 * @param difficulty used only when {@code kind} is {@link SeatKind#AI}
 */
public record Seat(String name, SeatKind kind, Difficulty difficulty) {

    public Seat {
        Objects.requireNonNull(name);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(difficulty);
    }

    public static Seat human(String name) {
        return new Seat(name, SeatKind.LOCAL_HUMAN, Difficulty.NORMAL);
    }

    public static Seat ai(String name, Difficulty difficulty) {
        return new Seat(name, SeatKind.AI, difficulty);
    }

    public static Seat remote(String name) {
        return new Seat(name, SeatKind.REMOTE, Difficulty.NORMAL);
    }

    /** Short description for the UI, e.g. "AI (Hard)". */
    public String describeKind() {
        return switch (kind) {
            case LOCAL_HUMAN -> "Human";
            case AI -> "AI (" + difficulty.label() + ")";
            case REMOTE -> "Network";
        };
    }
}
