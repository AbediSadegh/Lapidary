package dev.lapidary.assistant;

import dev.lapidary.ai.AiPlayer;
import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Rules;
import dev.lapidary.core.TurnDescriber;
import dev.lapidary.duel.DuelAi;
import dev.lapidary.duel.DuelDescriber;
import dev.lapidary.duel.DuelMove;
import dev.lapidary.duel.DuelRules;
import dev.lapidary.duel.DuelState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The strongest computer player's view of the turn to play, so the coach recommends real, legal
 * moves rather than guessing at them. Like every computer player it sees only what the player
 * about to move can see.
 */
final class EngineAdvice {

    /** The evaluator's units per prestige point. */
    private static final double POINT = 10;

    private EngineAdvice() {
    }

    /** Up to {@code count} options for the player about to move, best first; none once the game is over. */
    static List<String> options(Object state, int count) {
        return switch (state) {
            case GameState g when !g.isGameOver() -> classic(g, count);
            case DuelState d when !d.isGameOver() -> duel(d);
            default -> List.of();
        };
    }

    private static List<String> classic(GameState g, int count) {
        List<AiPlayer.RankedTurn> ranked = new AiPlayer(Difficulty.HARD, 0).rankTurns(g, count);
        List<String> options = new ArrayList<>();
        double best = ranked.getFirst().score();
        for (int i = 0; i < ranked.size(); i++) {
            AiPlayer.RankedTurn option = ranked.get(i);
            String move = String.join(" ", TurnDescriber.describe(g, option.turn(), Rules.apply(g, option.turn())));
            double behind = (best - option.score()) / POINT;
            String rating = i == 0 ? "the strongest" : behind < 0.05 ? "about as strong"
                    : String.format(Locale.ROOT, "about %.1f points weaker", behind);
            options.add("Option " + (i + 1) + " (" + rating + "): " + move);
        }
        return options;
    }

    private static List<String> duel(DuelState d) {
        DuelMove move = new DuelAi(Difficulty.HARD, 0).choose(d);
        return List.of("The strongest next step: " + String.join(" ", DuelDescriber.describe(d, move,
                DuelRules.apply(d, move))));
    }
}
