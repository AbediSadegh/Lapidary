package dev.lapidary.session;

import dev.lapidary.ai.AiPlayer;
import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.Expansion;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Rules;
import dev.lapidary.core.Turn;
import dev.lapidary.core.TurnCodec;
import dev.lapidary.core.TurnDescriber;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/** The classic game, with any of its expansion modules. A move is a whole turn. */
public final class ClassicRuleset implements Ruleset<GameState, Turn> {

    private final GameMode mode;

    public ClassicRuleset(Set<Expansion> expansions) {
        this.mode = GameMode.classic(expansions);
    }

    public ClassicRuleset() {
        this(Set.of());
    }

    @Override
    public GameMode mode() {
        return mode;
    }

    @Override
    public GameState newGame(List<String> names, long seed) {
        return GameState.newGame(names, seed, mode.expansions());
    }

    @Override
    public GameState apply(GameState state, Turn move) {
        return Rules.apply(state, Objects.requireNonNull(move));
    }

    @Override
    public int currentPlayer(GameState state) {
        return state.currentPlayer();
    }

    @Override
    public int moveCount(GameState state) {
        return state.turnsPlayed();
    }

    @Override
    public boolean isGameOver(GameState state) {
        return state.isGameOver();
    }

    @Override
    public List<Integer> winners(GameState state) {
        return state.winners();
    }

    @Override
    public int points(GameState state, int seat) {
        return state.player(seat).points();
    }

    @Override
    public int length(GameState state) {
        int players = state.playerCount();
        return (state.turnsPlayed() + players - 1) / players;
    }

    @Override
    public String progress(GameState state) {
        return "Round " + state.round();
    }

    @Override
    public List<String> describe(GameState before, Turn move, GameState after) {
        return TurnDescriber.describe(before, move, after);
    }

    @Override
    public String encode(Turn move) {
        return TurnCodec.encode(move);
    }

    @Override
    public Turn decode(String text) {
        return TurnCodec.decode(text);
    }

    @Override
    public Bot<GameState, Turn> bot(Difficulty difficulty, long seed) {
        return new AiPlayer(difficulty, seed)::chooseTurn;
    }
}
