package dev.lapidary.ai;

import dev.lapidary.core.Card;
import dev.lapidary.core.CardKind;
import dev.lapidary.core.City;
import dev.lapidary.core.Expansion;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Gem;
import dev.lapidary.core.Patron;
import dev.lapidary.core.PlayerState;
import dev.lapidary.core.Reservation;
import dev.lapidary.core.Rules;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.TradingPost;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Static evaluation of a position from one player's point of view. Higher is better for that
 * player. One prestige point is worth {@link #POINT} so the other terms read as fractions of a
 * point.
 *
 * <p>The evaluator only considers cards in {@code knownCards}: the cards the deciding player could
 * see when the decision was made. Cards revealed or drawn blind while simulating are ignored, so
 * the computer never profits from peeking at the decks.
 */
final class Evaluator {

    static final double POINT = 10.0;
    static final double WIN = 100_000.0;

    /** Tunable weights of the evaluation terms. */
    record Weights(double engine, double patron, double cardExponent,
                   double firstTarget, double secondTarget, double thirdTarget,
                   double token, double gold) {

        static final Weights DEFAULT = new Weights(13.0, 0.8, 1.5, 0.7, 0.35, 0.15, 0.3, 0.8);
    }

    private Evaluator() {
    }

    static double evaluate(GameState state, int seat, Set<Integer> knownCards) {
        return evaluate(state, seat, knownCards, Weights.DEFAULT);
    }

    static double evaluate(GameState state, int seat, Set<Integer> knownCards, Weights w) {
        PlayerState player = state.player(seat);
        if (state.isGameOver()) {
            List<Integer> winners = state.winners();
            return winners.contains(seat) ? WIN / winners.size() : -WIN + player.points() * POINT;
        }
        double target = state.uses(Expansion.CITIES)
                ? state.cities().stream().mapToInt(City::points).min().orElse(Rules.WINNING_POINTS)
                : Rules.WINNING_POINTS;
        double leaderProgress = state.players().stream().mapToInt(PlayerState::points).max().orElse(0) / target;
        double phase = Math.min(1.0, leaderProgress);

        TokenSet bonuses = player.bonuses();
        TokenSet tokens = player.tokens();
        List<Card> targets = targets(state, seat, knownCards);
        double[] colorDemand = colorDemand(state, targets, bonuses);

        double score = player.points() * POINT * (1.0 + 0.5 * phase);

        // Engine: card bonuses, worth less as the game nears its end.
        double engineWeight = w.engine() * (1.0 - 0.6 * phase);
        for (Gem gem : Gem.COLORS) {
            int b = bonuses.get(gem);
            double useful = Math.min(b, 4) + 0.35 * Math.max(0, b - 4);
            score += engineWeight * useful * (0.6 + 0.4 * colorDemand[gem.ordinal()]);
        }

        // Patrons still on the table: closer ones are worth more.
        for (Patron patron : state.patrons()) {
            int missing = patron.requirement().shortfallAfter(bonuses).total();
            score += patron.points() * POINT * w.patron() / (1.0 + missing) * (missing <= 3 ? 1.0 : 0.6);
        }

        // Cities: being close to fulfilling one ends the game in one's favour.
        for (City city : state.cities()) {
            int missingCards = city.requirement().shortfallAfter(bonuses).total() + sameColorShortfall(city, bonuses);
            int missingPoints = Math.max(0, city.points() - player.points());
            score += 3 * POINT / (1.0 + missingCards + 0.5 * missingPoints);
        }

        // Trading posts: owned powers, and the next ones within reach.
        if (state.uses(Expansion.TRADING_POSTS)) {
            score += player.posts().size() * 0.9 * POINT;
            for (TradingPost post : TradingPost.values()) {
                if (!player.has(post)) {
                    score += 0.4 * POINT / (1.0 + post.requirement().shortfallAfter(bonuses).total());
                }
            }
        }

        // Strongholds standing guard, more so when stacked towards a conquest.
        for (var e : state.garrisons().entrySet()) {
            if (e.getValue().seat() == seat) {
                score += 0.6 * e.getValue().count() * e.getValue().count();
            }
        }

        // Purchasing power: how close the best cards are to being bought.
        List<Double> cardValues = new ArrayList<>();
        int goldCards = (int) player.purchased().stream().filter(c -> c.kind() == CardKind.DOUBLE_GOLD).count();
        for (Card card : targets) {
            double turns;
            double worth = card.points() * POINT;
            Gem color = card.bonus() != null ? card.bonus() : bestColor(colorDemand, bonuses);
            if (card.kind() == CardKind.SACRIFICE) {
                if (player.cardsOf(card.sacrificeColor()).size() < Rules.SACRIFICED_CARDS) {
                    continue;
                }
                turns = 1.0;
                worth -= 2 * engineWeight;
            } else {
                if (card.kind().needsAssociation() && bonuses.total() == 0) {
                    continue;
                }
                int shortage = card.cost().shortfallAfter(bonuses).shortfallAfter(tokens).colorTotal();
                int effective = Math.max(0, shortage - tokens.get(Gem.GOLD) - Rules.VIRTUAL_GOLD * goldCards);
                turns = Math.ceil(effective / 3.0) + 1.0;
            }
            if (color != null && card.kind() != CardKind.DOUBLE_GOLD) {
                worth += card.kind().bonusCount() * engineWeight * (0.6 + 0.4 * colorDemand[color.ordinal()]);
            } else if (card.kind() == CardKind.DOUBLE_GOLD) {
                worth += 2 * w.gold() * 3;
            }
            if (card.kind().freeTier() > 0) {
                worth += (card.kind().freeTier() + 1) * POINT * 0.6;
            }
            cardValues.add(worth / Math.pow(turns, w.cardExponent()));
        }
        cardValues.sort((a, b) -> Double.compare(b, a));
        double[] weights = {w.firstTarget(), w.secondTarget(), w.thirdTarget()};
        for (int i = 0; i < Math.min(weights.length, cardValues.size()); i++) {
            score += weights[i] * cardValues.get(i);
        }

        // Tokens have value of their own; gold is flexible.
        score += w.token() * tokens.colorTotal() + w.gold() * tokens.get(Gem.GOLD);
        score += 2 * w.gold() * goldCards;

        // A reserve slot holding a card far from reach is a burden.
        for (Reservation r : player.reserved()) {
            int shortage = r.card().cost().shortfallAfter(bonuses).total();
            score -= shortage > 6 ? 2.0 : 0.5;
        }
        return score;
    }

    private static int sameColorShortfall(City city, TokenSet bonuses) {
        if (city.sameColor() == 0) {
            return 0;
        }
        int best = Integer.MAX_VALUE;
        for (Gem gem : Gem.COLORS) {
            if (city.requirement().get(gem) == 0) {
                best = Math.min(best, Math.max(0, city.sameColor() - bonuses.get(gem)));
            }
        }
        return best == Integer.MAX_VALUE ? city.sameColor() : best;
    }

    private static Gem bestColor(double[] demand, TokenSet bonuses) {
        Gem best = null;
        for (Gem gem : Gem.COLORS) {
            if (bonuses.get(gem) > 0 && (best == null || demand[gem.ordinal()] > demand[best.ordinal()])) {
                best = gem;
            }
        }
        return best;
    }

    /** Cards the player may aim for: known face-up cards they may take and their known reserved cards. */
    static List<Card> targets(GameState state, int seat, Set<Integer> knownCards) {
        List<Card> targets = new ArrayList<>();
        for (int tier = 1; tier <= GameState.TIERS; tier++) {
            for (Card card : state.faceUp(tier)) {
                if (knownCards.contains(card.id()) && !Rules.isBlocked(state, seat, card.id())) {
                    targets.add(card);
                }
            }
        }
        for (Reservation r : state.player(seat).reserved()) {
            if (knownCards.contains(r.card().id())) {
                targets.add(r.card());
            }
        }
        return targets;
    }

    /** Relative demand (0..1) for each colour's bonus among targets, patrons and cities. */
    static double[] colorDemand(GameState state, List<Card> targets, TokenSet bonuses) {
        double[] demand = new double[Gem.values().length];
        for (Card card : targets) {
            TokenSet need = card.cost().shortfallAfter(bonuses);
            for (Gem gem : Gem.COLORS) {
                demand[gem.ordinal()] += Math.min(need.get(gem), 4) * (1 + card.points() * 0.25);
            }
        }
        for (Patron patron : state.patrons()) {
            TokenSet need = patron.requirement().shortfallAfter(bonuses);
            for (Gem gem : Gem.COLORS) {
                demand[gem.ordinal()] += need.get(gem) * 1.5;
            }
        }
        for (City city : state.cities()) {
            TokenSet need = city.requirement().shortfallAfter(bonuses);
            for (Gem gem : Gem.COLORS) {
                demand[gem.ordinal()] += need.get(gem) * 1.2;
            }
        }
        double max = 0;
        for (double d : demand) {
            max = Math.max(max, d);
        }
        if (max > 0) {
            for (int i = 0; i < demand.length; i++) {
                demand[i] /= max;
            }
        }
        return demand;
    }
}
