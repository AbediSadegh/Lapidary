package dev.lapidary.duel;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.session.GameMode;
import dev.lapidary.session.Ruleset;

import java.util.List;

/** The duel, optionally with the Counterfeiters module. A move is one decision of a turn. */
public final class DuelRuleset implements Ruleset<DuelState, DuelMove> {

    private final GameMode mode;

    public DuelRuleset(boolean counterfeiters) {
        this.mode = GameMode.duel(counterfeiters);
    }

    @Override
    public GameMode mode() {
        return mode;
    }

    @Override
    public DuelState newGame(List<String> names, long seed) {
        return DuelState.newGame(names, seed, mode.counterfeiters());
    }

    @Override
    public DuelState apply(DuelState state, DuelMove move) {
        return DuelRules.apply(state, move);
    }

    @Override
    public int currentPlayer(DuelState state) {
        return state.currentPlayer();
    }

    @Override
    public int moveCount(DuelState state) {
        return state.moves();
    }

    @Override
    public boolean isGameOver(DuelState state) {
        return state.isGameOver();
    }

    @Override
    public List<Integer> winners(DuelState state) {
        return state.isGameOver() ? List.of(state.winner()) : List.of();
    }

    @Override
    public int points(DuelState state, int seat) {
        return state.player(seat).points();
    }

    @Override
    public int length(DuelState state) {
        return state.turns();
    }

    @Override
    public String progress(DuelState state) {
        return "Turn " + (state.turns() + 1);
    }

    @Override
    public List<String> describe(DuelState before, DuelMove move, DuelState after) {
        return DuelDescriber.describe(before, move, after);
    }

    @Override
    public String encode(DuelMove move) {
        return DuelCodec.encode(move);
    }

    @Override
    public DuelMove decode(String text) {
        return DuelCodec.decode(text);
    }

    @Override
    public Bot<DuelState, DuelMove> bot(Difficulty difficulty, long seed) {
        return new DuelAi(difficulty, seed)::choose;
    }
}
