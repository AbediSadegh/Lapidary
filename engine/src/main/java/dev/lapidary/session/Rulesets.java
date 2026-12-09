package dev.lapidary.session;

import dev.lapidary.core.GameState;
import dev.lapidary.core.Turn;
import dev.lapidary.duel.DuelMove;
import dev.lapidary.duel.DuelRuleset;
import dev.lapidary.duel.DuelState;

/** Picks the ruleset of a game mode, and recovers typed sessions from untyped ones. */
public final class Rulesets {

    private Rulesets() {
    }

    public static Ruleset<?, ?> of(GameMode mode) {
        return switch (mode.family()) {
            case CLASSIC -> new ClassicRuleset(mode.expansions());
            case DUEL -> new DuelRuleset(mode.counterfeiters());
        };
    }

    /** The session as a classic game. @throws IllegalArgumentException if it is a duel */
    @SuppressWarnings("unchecked")
    public static GameSession<GameState, Turn> classic(GameSession<?, ?> session) {
        if (session.ruleset().mode().family() != GameMode.Family.CLASSIC) {
            throw new IllegalArgumentException("Not a classic game");
        }
        return (GameSession<GameState, Turn>) session;
    }

    /** The session as a duel. @throws IllegalArgumentException if it is a classic game */
    @SuppressWarnings("unchecked")
    public static GameSession<DuelState, DuelMove> duel(GameSession<?, ?> session) {
        if (session.ruleset().mode().family() != GameMode.Family.DUEL) {
            throw new IllegalArgumentException("Not a duel");
        }
        return (GameSession<DuelState, DuelMove>) session;
    }
}
