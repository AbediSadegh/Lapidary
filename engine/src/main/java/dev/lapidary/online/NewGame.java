package dev.lapidary.online;

import dev.lapidary.ai.Difficulty;

import java.util.List;
import java.util.Objects;

/**
 * A request to create a game, sent to {@code POST /api/games}. The person creating it joins
 * afterwards like everyone else, taking the first seat for a person.
 *
 * @param host   the creator's name, used for the game's title
 * @param mode   the game, as {@link dev.lapidary.session.GameMode#encode()} writes it
 * @param seats  every seat in order: at least one for a person
 * @param listed     whether the game appears in the public list; otherwise only its code finds it
 * @param commentary asks for live commentary, if the server offers it
 */
public record NewGame(String host, String mode, List<Seat> seats, boolean listed, Boolean commentary) {

    /**
     * A seat for a person, or for a computer player of the given difficulty.
     *
     * @param difficulty ignored for people; computers default to {@link Difficulty#NORMAL}
     */
    public record Seat(boolean computer, Difficulty difficulty) {

        public static Seat person() {
            return new Seat(false, null);
        }

        public static Seat computerPlayer(Difficulty difficulty) {
            return new Seat(true, Objects.requireNonNull(difficulty));
        }
    }

    public NewGame {
        seats = seats == null ? List.of() : List.copyOf(seats);
        commentary = Boolean.TRUE.equals(commentary); // optional in requests
    }

    /** A game without live commentary. */
    public NewGame(String host, String mode, List<Seat> seats, boolean listed) {
        this(host, mode, seats, listed, false);
    }
}
