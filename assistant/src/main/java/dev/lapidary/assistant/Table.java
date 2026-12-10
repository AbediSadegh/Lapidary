package dev.lapidary.assistant;

import dev.lapidary.core.GameState;
import dev.lapidary.duel.DuelState;
import dev.lapidary.session.GameMode;

import java.util.List;
import java.util.Objects;

/**
 * A game as a role sees it at one moment.
 *
 * @param mode   the game and its modules
 * @param state  the game: a classic {@link GameState} or a {@link DuelState}
 * @param viewer the seat whose eyes the role borrows, whose own face-down cards it may see; or
 *               {@link #EVERYONE} for only what every player sees
 * @param seats  who plays each seat, in a few words: "a person here", "the computer (Hard)"
 * @param recent the latest turns as the game log tells them, oldest first
 */
public record Table(GameMode mode, Object state, int viewer, List<String> seats, List<String> recent) {

    /** The viewer for roles that speak to everyone, and so see only what everyone sees. */
    public static final int EVERYONE = -1;

    public Table {
        Objects.requireNonNull(mode);
        Objects.requireNonNull(state);
        if (!(state instanceof GameState) && !(state instanceof DuelState)) {
            throw new IllegalArgumentException("Not a game: " + state.getClass().getName());
        }
        seats = List.copyOf(seats);
        recent = List.copyOf(recent);
        if (viewer < EVERYONE || viewer >= seats.size()) {
            throw new IllegalArgumentException("No seat " + viewer);
        }
    }

    /** The same moment as every player sees it. */
    public Table seenByEveryone() {
        return new Table(mode, state, EVERYONE, seats, recent);
    }

    /** The seat about to move. */
    public int current() {
        return state instanceof GameState g ? g.currentPlayer() : ((DuelState) state).currentPlayer();
    }

    public boolean isOver() {
        return state instanceof GameState g ? g.isGameOver() : ((DuelState) state).isGameOver();
    }

    public String name(int seat) {
        return state instanceof GameState g ? g.player(seat).name() : ((DuelState) state).player(seat).name();
    }
}
