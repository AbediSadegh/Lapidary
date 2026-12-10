package dev.lapidary.online;

import dev.lapidary.session.GameMode;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A game on a server, as {@code GET /api/games} lists it.
 *
 * @param code   short code that identifies the game; friends join a private game with it
 * @param title  for example "Ada's game"
 * @param mode   the game, as {@link GameMode#encode()} writes it
 * @param listed     whether the game appears in the public list
 * @param commentary whether a commentator talks the players through the game
 */
public record GameSummary(String code, String title, String mode, Status status, List<Seat> seats, boolean listed,
                          Boolean commentary) {

    /** Where a game is in its life. */
    public enum Status {
        /** Waiting for people to fill the open seats; it starts when the last one joins. */
        WAITING,
        PLAYING,
        FINISHED
    }

    /** Who is in a seat. */
    public enum SeatKind { OPEN, PERSON, COMPUTER }

    /** One seat; the name is empty while the seat is open. */
    public record Seat(String name, SeatKind kind) {
        public Seat {
            Objects.requireNonNull(name);
            Objects.requireNonNull(kind);
        }
    }

    public GameSummary {
        Objects.requireNonNull(code);
        Objects.requireNonNull(title);
        Objects.requireNonNull(mode);
        Objects.requireNonNull(status);
        seats = List.copyOf(seats);
        commentary = Boolean.TRUE.equals(commentary); // absent from servers that predate it
    }

    /** A game without live commentary. */
    public GameSummary(String code, String title, String mode, Status status, List<Seat> seats, boolean listed) {
        this(code, title, mode, status, seats, listed, false);
    }

    /** Seats still waiting for a person. */
    public int openSeats() {
        return (int) seats.stream().filter(s -> s.kind() == SeatKind.OPEN).count();
    }

    /** Whether someone could join now. */
    public boolean joinable() {
        return status == Status.WAITING && openSeats() > 0;
    }

    /** The game mode, or empty if this client does not know it (a newer server). */
    public Optional<GameMode> gameMode() {
        try {
            return Optional.of(GameMode.decode(mode));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
