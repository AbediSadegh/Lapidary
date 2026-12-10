package dev.lapidary.ai;

import dev.lapidary.core.Action;
import dev.lapidary.core.Action.BuyCard;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.Action.TakeGems;
import dev.lapidary.core.Card;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Gem;
import dev.lapidary.core.Patron;
import dev.lapidary.core.PlayerState;
import dev.lapidary.core.Purchases;
import dev.lapidary.core.Reservation;
import dev.lapidary.core.Rules;
import dev.lapidary.core.StrongholdMove;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.TradingPost;
import dev.lapidary.core.Turn;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * A computer player. It only uses information its seat may see: it never reads the decks or the
 * face-down cards other players reserved.
 */
public final class AiPlayer {

    private static final int HARD_CANDIDATES = 8;
    /**
     * Penalty for a turn that leaves the player's hand unchanged (taking gems only to return the
     * same ones). Such turns waste time and, played by everyone, would stall the game forever.
     */
    private static final double NO_OP_PENALTY = 1.5 * Evaluator.POINT;
    private static final double HARD_OPPONENT_WEIGHT = 0.35;

    private final Difficulty difficulty;
    private final Random random;
    private final Evaluator.Weights weights;

    public AiPlayer(Difficulty difficulty, long seed) {
        this(difficulty, seed, Evaluator.Weights.DEFAULT);
    }

    AiPlayer(Difficulty difficulty, long seed, Evaluator.Weights weights) {
        this.difficulty = Objects.requireNonNull(difficulty);
        this.random = new Random(seed);
        this.weights = Objects.requireNonNull(weights);
    }

    public Difficulty difficulty() {
        return difficulty;
    }

    /** Chooses a complete, legal turn for the current player. */
    public Turn chooseTurn(GameState state) {
        if (state.isGameOver()) {
            throw new IllegalStateException("The game is over");
        }
        int seat = state.currentPlayer();
        Set<Integer> known = knownCards(state, seat);
        List<Candidate> candidates = candidates(state, seat, known);
        return switch (difficulty) {
            case EASY -> pickNoisy(candidates, 9.0).turn();
            case NORMAL -> pickNoisy(candidates, 0.5).turn();
            case HARD -> pickWithLookahead(candidates, seat, known).turn();
        };
    }

    private record Candidate(Turn turn, GameState next, double score) {
    }

    /**
     * A complete turn and how good this player judges it for the seat about to move; higher is
     * better, in the evaluator's units, in which a prestige point is worth ten.
     */
    public record RankedTurn(Turn turn, double score) {
    }

    /**
     * The best turns for the player about to move, best first, judged as this player would but
     * without the randomness it plays with: suggestions to show a person. Like every computer
     * player it looks only at cards that player can see.
     */
    public List<RankedTurn> rankTurns(GameState state, int limit) {
        if (state.isGameOver()) {
            throw new IllegalStateException("The game is over");
        }
        int seat = state.currentPlayer();
        Set<Integer> known = knownCards(state, seat);
        List<Candidate> shortlist = candidates(state, seat, known).stream()
                .sorted(Comparator.comparingDouble(Candidate::score).reversed())
                .limit(Math.max(limit, HARD_CANDIDATES))
                .toList();
        return shortlist.stream()
                .map(c -> new RankedTurn(c.turn(),
                        difficulty == Difficulty.HARD ? lookahead(c.next(), seat, known) : c.score()))
                .sorted(Comparator.comparingDouble(RankedTurn::score).reversed())
                .limit(limit)
                .toList();
    }

    /** Cards the seat can see: the display, its own reserve, and face-up reserves of others. */
    static Set<Integer> knownCards(GameState state, int seat) {
        Set<Integer> known = new HashSet<>();
        for (int tier = 1; tier <= GameState.TIERS; tier++) {
            for (Card card : state.faceUp(tier)) {
                known.add(card.id());
            }
        }
        for (int i = 0; i < state.playerCount(); i++) {
            for (Reservation r : state.player(i).reserved()) {
                if (i == seat || !r.blind()) {
                    known.add(r.card().id());
                }
            }
        }
        return known;
    }

    private List<Candidate> candidates(GameState state, int seat, Set<Integer> known) {
        List<Candidate> result = new ArrayList<>();
        for (Action action : Rules.legalActions(state)) {
            if (action instanceof BuyCard buy && !known.contains(buy.cardId())) {
                continue; // an opponent's face-down card, simulated from our point of view
            }
            Turn turn = completeTurn(state, action, known);
            GameState next = Rules.apply(state, turn);
            double score = Evaluator.evaluate(next, seat, known, weights);
            if (next.player(seat).tokens().equals(state.player(seat).tokens())
                    && next.player(seat).purchased().size() == state.player(seat).purchased().size()
                    && next.player(seat).reserved().size() == state.player(seat).reserved().size()) {
                score -= NO_OP_PENALTY;
            }
            result.add(new Candidate(turn, next, score));
        }
        if (result.isEmpty()) {
            // Only reachable when the sole legal moves buy unknown cards; any legal move will do.
            Action action = Rules.legalActions(state).getFirst();
            Turn turn = completeTurn(state, action, known);
            GameState next = Rules.apply(state, turn);
            result.add(new Candidate(turn, next, Evaluator.evaluate(next, seat, known, weights)));
        }
        return result;
    }

    private Candidate pickNoisy(List<Candidate> candidates, double noise) {
        Candidate best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (Candidate c : candidates) {
            double score = c.score() + random.nextGaussian() * noise;
            if (score > bestScore) {
                bestScore = score;
                best = c;
            }
        }
        return best;
    }

    private Candidate pickWithLookahead(List<Candidate> candidates, int seat, Set<Integer> known) {
        List<Candidate> shortlist = candidates.stream()
                .sorted(Comparator.comparingDouble(Candidate::score).reversed())
                .limit(HARD_CANDIDATES)
                .toList();
        Candidate best = shortlist.getFirst();
        double bestScore = Double.NEGATIVE_INFINITY;
        for (Candidate c : shortlist) {
            double score = lookahead(c.next(), seat, known) + random.nextGaussian() * 0.1;
            if (score > bestScore) {
                bestScore = score;
                best = c;
            }
        }
        return best;
    }

    /** Lets every opponent play its greedy reply, then our own best follow-up, and scores that. */
    private double lookahead(GameState state, int seat, Set<Integer> known) {
        GameState s = state;
        while (!s.isGameOver() && s.currentPlayer() != seat) {
            s = greedyMove(s, known).next();
        }
        if (!s.isGameOver()) {
            s = greedyMove(s, known).next();
        }
        double opponents = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < s.playerCount(); i++) {
            if (i != seat) {
                opponents = Math.max(opponents, Evaluator.evaluate(s, i, known, weights));
            }
        }
        return Evaluator.evaluate(s, seat, known, weights) - HARD_OPPONENT_WEIGHT * opponents;
    }

    private Candidate greedyMove(GameState state, Set<Integer> known) {
        int mover = state.currentPlayer();
        return candidates(state, mover, known).stream()
                .max(Comparator.comparingDouble(Candidate::score))
                .orElseThrow();
    }

    /**
     * Adds what the action leaves to decide: the choices of a purchase or of a trading post's
     * power, a conquest, the token returns, the patron and the trading post gained.
     */
    static Turn completeTurn(GameState state, Action action, Set<Integer> known) {
        int seat = state.currentPlayer();
        Action full = completeAction(state, action, known, false);
        GameState acted = Rules.afterAction(state, full);
        BuyCard conquest = null;
        Optional<Card> target = Rules.conquestTarget(acted);
        if (target.isPresent()) {
            BuyCard candidate = (BuyCard) completeAction(acted, new BuyCard(target.get().id()), known, true);
            GameState conquered = Rules.afterConquest(acted, candidate);
            if (Evaluator.evaluate(conquered, seat, known) > Evaluator.evaluate(acted, seat, known)) {
                conquest = candidate;
                acted = conquered;
            }
        }
        TokenSet discards = chooseDiscards(acted, seat, Rules.excessTokens(acted), known);
        List<Patron> eligible = Rules.eligiblePatrons(acted);
        int patronId = Turn.NO_PATRON;
        if (eligible.size() > 1) {
            double best = Double.NEGATIVE_INFINITY;
            for (Patron patron : eligible) {
                GameState next = Rules.apply(state, new Turn(full, conquest, discards, patron.id(), null));
                // All patrons score the same; prefer leaving the ones opponents are far from.
                double score = Evaluator.evaluate(next, seat, known)
                        - opponentPatronThreat(next, seat);
                if (score > best) {
                    best = score;
                    patronId = patron.id();
                }
            }
        }
        TradingPost post = null;
        GameState beforePost = Rules.afterConquest(Rules.afterAction(state, full), conquest);
        List<TradingPost> posts = Rules.eligiblePosts(beforePost);
        if (posts.size() > 1) {
            double best = Double.NEGATIVE_INFINITY;
            for (TradingPost p : posts) {
                double score = Evaluator.evaluate(Rules.apply(state, new Turn(full, conquest, discards, patronId, p)), seat, known);
                if (score > best) {
                    best = score;
                    post = p;
                }
            }
        }
        return new Turn(full, conquest, discards, patronId, post);
    }

    /** Fills in the decisions an action needs in the expansions. */
    static Action completeAction(GameState state, Action action, Set<Integer> known, boolean conquest) {
        return switch (action) {
            case BuyCard buy -> {
                Card card = (conquest ? state.displayedCard(buy.cardId()) : Purchases.locate(state, buy.cardId())).orElseThrow();
                yield Purchases.complete(state, buy.cardId(), conquest,
                        Purchases.fewestGoldCards(state.current(), card), new Chooser(state, known));
            }
            case TakeGems take when state.current().has(TradingPost.MARKET)
                    && take.gems().max() == 2 && take.gems().distinctKinds() == 1 -> {
                Gem pair = Gem.COLORS.stream().filter(g -> take.gems().get(g) == 2).findFirst().orElseThrow();
                TokenSet bank = state.bank().minus(take.gems());
                List<Gem> options = Gem.COLORS.stream().filter(g -> g != pair && bank.get(g) > 0).toList();
                yield options.isEmpty() ? take
                        : new TakeGems(take.gems(), mostWanted(state, options, known));
            }
            case ReserveFromDeck r when state.current().has(TradingPost.SCOUTS) -> {
                List<Card> deck = r.orient() ? state.orientDeck(r.tier()) : state.deck(r.tier());
                // The two drawn cards are seen before one is kept.
                yield deck.size() >= 2 && worth(deck.get(1)) > worth(deck.get(0))
                        ? new ReserveFromDeck(r.tier(), r.orient(), 1) : r;
            }
            default -> action;
        };
    }

    private static double worth(Card card) {
        return card.points() * 2.0 + card.kind().bonusCount() + (card.kind().freeTier() > 0 ? 2 : 0);
    }

    private static Gem mostWanted(GameState state, List<Gem> options, Set<Integer> known) {
        double[] demand = Evaluator.colorDemand(state, Evaluator.targets(state, state.currentPlayer(), known),
                state.current().bonuses());
        return options.stream().max(Comparator.comparingDouble(g -> demand[g.ordinal()])).orElseThrow();
    }

    /** Heuristic answers for the decisions of a purchase. */
    private record Chooser(GameState state, Set<Integer> known) implements Purchases.Chooser {

        @Override
        public Gem association(Card card, List<Gem> options) {
            TokenSet bonuses = state.current().bonuses();
            double[] demand = Evaluator.colorDemand(state, Evaluator.targets(state, state.currentPlayer(), known), bonuses);
            return options.stream()
                    .max(Comparator.comparingDouble((Gem g) -> demand[g.ordinal()] + 0.05 * bonuses.get(g)))
                    .orElseThrow();
        }

        @Override
        public List<Integer> sacrifice(Card card, List<List<Integer>> options) {
            return options.stream().min(Comparator.comparingDouble(ids -> ids.stream()
                    .mapToDouble(id -> Purchases.locateOwned(state.current(), id).map(c -> c.points() * 3.0
                            + c.kind().bonusCount()).orElse(0.0)).sum())).orElseThrow();
        }

        @Override
        public Card freeCard(Card source, List<Card> options) {
            return options.stream().max(Comparator.comparingDouble(AiPlayer::worth)).orElseThrow();
        }

        @Override
        public Gem postGem(List<Gem> options) {
            return mostWanted(state, options, known);
        }

        @Override
        public StrongholdMove stronghold(List<StrongholdMove> options) {
            int seat = state.currentPlayer();
            return options.stream().max(Comparator.comparingDouble(m -> strongholdScore(m, seat))).orElseThrow();
        }

        private double strongholdScore(StrongholdMove move, int seat) {
            return switch (move) {
                case StrongholdMove.Place(int to) -> cardValue(to, seat) + 2.0 * own(to, seat);
                case StrongholdMove.Move(int from, int to) -> cardValue(to, seat) + 2.0 * own(to, seat)
                        - cardValue(from, seat) - 2.0 * (own(from, seat) - 1) - 0.5;
                case StrongholdMove.Remove(int id) -> 0.8 * cardValue(id, seat);
            };
        }

        private int own(int cardId, int seat) {
            return state.garrison(cardId).filter(g -> g.seat() == seat).map(g -> g.count()).orElse(0);
        }

        private double cardValue(int cardId, int seat) {
            Card card = state.displayedCard(cardId).orElse(null);
            if (card == null) {
                return 0;
            }
            PlayerState me = state.player(seat);
            int missing = card.cost().shortfallAfter(me.bonuses()).shortfallAfter(me.tokens()).colorTotal();
            return card.points() * 2.0 + 1 + (missing <= 3 ? 2 : 0);
        }
    }

    private static double opponentPatronThreat(GameState state, int seat) {
        double threat = 0;
        for (int i = 0; i < state.playerCount(); i++) {
            if (i == seat) {
                continue;
            }
            TokenSet bonuses = state.player(i).bonuses();
            for (Patron p : state.patrons()) {
                threat += 1.0 / (1 + p.requirement().shortfallAfter(bonuses).total());
            }
        }
        return threat;
    }

    /**
     * Returns surplus tokens first: gems beyond what the nearest known targets still need, and
     * gold last of all.
     */
    static TokenSet chooseDiscards(GameState acted, int seat, int excess, Set<Integer> known) {
        if (excess == 0) {
            return TokenSet.EMPTY;
        }
        PlayerState player = acted.player(seat);
        TokenSet bonuses = player.bonuses();
        TokenSet need = TokenSet.EMPTY;
        List<Card> targets = Evaluator.targets(acted, seat, known).stream()
                .sorted(Comparator.comparingInt(c -> c.cost().shortfallAfter(bonuses).total()))
                .limit(3)
                .toList();
        for (Card card : targets) {
            TokenSet cardNeed = card.cost().shortfallAfter(bonuses);
            for (Gem gem : Gem.COLORS) {
                need = need.with(gem, Math.max(need.get(gem), cardNeed.get(gem)));
            }
        }
        TokenSet hand = player.tokens();
        TokenSet discards = TokenSet.EMPTY;
        for (int i = 0; i < excess; i++) {
            Gem drop = null;
            double lowest = Double.POSITIVE_INFINITY;
            for (Gem gem : Gem.values()) {
                int held = hand.get(gem) - discards.get(gem);
                if (held == 0) {
                    continue;
                }
                double keep = gem == Gem.GOLD ? 100 : (held <= need.get(gem) ? 10 + need.get(gem) : 1.0 / held);
                if (keep < lowest) {
                    lowest = keep;
                    drop = gem;
                }
            }
            discards = discards.plus(Objects.requireNonNull(drop), 1);
        }
        return discards;
    }
}
