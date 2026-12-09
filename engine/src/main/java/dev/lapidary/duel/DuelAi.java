package dev.lapidary.duel;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.duel.DuelMove.ActivateBribe;
import dev.lapidary.duel.DuelMove.ActivateDig;
import dev.lapidary.duel.DuelMove.ActivateExtraTurn;
import dev.lapidary.duel.DuelMove.ActivateSteal;
import dev.lapidary.duel.DuelMove.Buy;
import dev.lapidary.duel.DuelMove.BuyCounterfeiter;
import dev.lapidary.duel.DuelMove.ChooseRoyal;
import dev.lapidary.duel.DuelMove.ChooseTarget;
import dev.lapidary.duel.DuelMove.Discard;
import dev.lapidary.duel.DuelMove.EndTurn;
import dev.lapidary.duel.DuelMove.Pass;
import dev.lapidary.duel.DuelMove.PickCells;
import dev.lapidary.duel.DuelMove.Replenish;
import dev.lapidary.duel.DuelMove.Reserve;
import dev.lapidary.duel.DuelMove.Steal;
import dev.lapidary.duel.DuelMove.TakeTokens;
import dev.lapidary.duel.DuelMove.Target;
import dev.lapidary.duel.DuelMove.UsePrivileges;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

/**
 * A computer duellist. Each candidate move is played out to the end of its own turn, choosing
 * the following steps greedily, and the position reached is scored. It never reads the decks or
 * the opponent's face-down reserves, and simulates random refills with its own dice rather than
 * the game's.
 */
public final class DuelAi {

    private static final double WIN = 1_000_000;
    private static final int ROLLOUT_STEPS = 8;
    private static final int HARD_SHORTLIST = 6;

    private final Difficulty difficulty;
    private final Random random;

    public DuelAi(Difficulty difficulty, long seed) {
        this.difficulty = Objects.requireNonNull(difficulty);
        this.random = new Random(seed);
    }

    public DuelMove choose(DuelState state) {
        if (state.isGameOver()) {
            throw new IllegalStateException("The game is over");
        }
        int me = state.currentPlayer();
        Set<Integer> known = known(state, me);
        List<DuelMove> moves = candidates(state, known);
        if (moves.size() == 1) {
            return moves.getFirst();
        }
        double noise = switch (difficulty) {
            case EASY -> 14.0;
            case NORMAL -> 2.0;
            case HARD -> 0.3;
        };
        record Scored(DuelMove move, DuelState end, double score) {
        }
        List<Scored> scored = new ArrayList<>();
        for (DuelMove move : moves) {
            DuelState end = rollout(simulate(state, move), me, state.turns(), known);
            scored.add(new Scored(move, end, value(end, me, known)));
        }
        if (difficulty == Difficulty.HARD) {
            scored.sort(Comparator.comparingDouble(Scored::score).reversed());
            List<Scored> shortlist = scored.subList(0, Math.min(HARD_SHORTLIST, scored.size()));
            List<Scored> deeper = new ArrayList<>();
            for (Scored s : shortlist) {
                DuelState reply = s.end();
                if (!reply.isGameOver() && reply.currentPlayer() != me) {
                    reply = rollout(reply, reply.currentPlayer(), reply.turns(), known);
                }
                deeper.add(new Scored(s.move(), s.end(), 0.5 * s.score() + 0.5 * value(reply, me, known)));
            }
            scored = deeper;
        }
        Scored best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (Scored s : scored) {
            double v = s.score() + random.nextGaussian() * noise;
            if (v > bestScore) {
                bestScore = v;
                best = s;
            }
        }
        return Objects.requireNonNull(best).move();
    }

    /** Applies a move, replacing the game's randomness with the computer's own for refills. */
    private DuelState simulate(DuelState state, DuelMove move) {
        DuelState s = move instanceof Replenish || move instanceof ChooseRoyal || move instanceof ActivateBribe
                ? state.withRandomness(random.nextLong()) : state;
        return DuelRules.apply(s, move);
    }

    /** Plays the rest of {@code seat}'s turn greedily, one step at a time. */
    private DuelState rollout(DuelState s, int seat, int turn, Set<Integer> known) {
        for (int step = 0; step < ROLLOUT_STEPS && !s.isGameOver() && s.currentPlayer() == seat && s.turns() == turn; step++) {
            DuelState best = null;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (DuelMove m : candidates(s, known)) {
                DuelState next = simulate(s, m);
                double v = value(next, seat, known);
                if (v > bestScore) {
                    bestScore = v;
                    best = next;
                }
            }
            if (best == null) {
                break;
            }
            s = best;
        }
        return s;
    }

    private static Set<Integer> known(DuelState s, int me) {
        Set<Integer> known = new HashSet<>();
        for (int level = 1; level <= 3; level++) {
            s.pyramid(level).stream().filter(Objects::nonNull).forEach(c -> known.add(c.id()));
        }
        for (int seat = 0; seat < 2; seat++) {
            for (DuelPlayer.Reserved r : s.player(seat).reserved()) {
                if (seat == me || !r.blind()) {
                    known.add(r.card().id());
                }
            }
        }
        return known;
    }

    // ---------------------------------------------------------------- candidates

    List<DuelMove> candidates(DuelState s, Set<Integer> known) {
        List<DuelMove> out = new ArrayList<>();
        DuelPlayer me = s.current();
        if (s.nextPending().isPresent()) {
            pendingCandidates(s, s.nextPending().get(), known, out);
            return out.isEmpty() ? List.of(new PickCells(List.of())) : out;
        }
        switch (s.phase()) {
            case MAIN -> {
                if (DuelRules.mustReplenish(s)) {
                    return List.of(new Replenish());
                }
                if (DuelRules.canPass(s)) {
                    return List.of(new Pass());
                }
                DuelRules.lines(s).forEach(l -> out.add(new TakeTokens(l)));
                if (DuelRules.canReserve(s)) {
                    int gold = DuelRules.cellsWhere(s, t -> t == Token.GOLD).getFirst();
                    for (int level = 1; level <= 3; level++) {
                        s.pyramid(level).stream().filter(Objects::nonNull)
                                .forEach(c -> out.add(new Reserve(gold, List.of(new Target.PyramidCard(c.id())))));
                        if (!s.deck(level).isEmpty()) {
                            out.add(new Reserve(gold, List.of(new Target.Deck(level))));
                        }
                    }
                }
                for (int level = 1; level <= 3; level++) {
                    s.pyramid(level).stream().filter(Objects::nonNull).forEach(c -> addBuys(me, c, out));
                }
                me.reserved().forEach(r -> addBuys(me, r.card(), out));
                for (Counterfeiter cf : s.market()) {
                    if (cf != null) {
                        DuelRules.paymentOptions(me, cf.cost()).stream().limit(3)
                                .forEach(p -> out.add(new BuyCounterfeiter(cf.id(), p)));
                    }
                }
                if (DuelRules.canUsePrivileges(s)) {
                    List<Integer> best = bestCells(s, DuelRules.cellsWhere(s, DuelRules::isTakeable), known);
                    int bonus = DuelRules.privilegeBonus(s);
                    for (int k = 1; k <= me.privileges(); k++) {
                        int take = Math.min(best.size(), k + bonus);
                        if (take >= k) {
                            out.add(new UsePrivileges(k, best.subList(0, take)));
                        }
                    }
                }
                if (DuelRules.canReplenish(s)) {
                    out.add(new Replenish());
                }
            }
            case END -> {
                out.add(new EndTurn());
                for (Counterfeiter cf : DuelRules.activatable(s)) {
                    switch (cf.power()) {
                        case EXTRA_TURN -> out.add(new ActivateExtraTurn(cf.id()));
                        case STEAL -> stealable(s).forEach(t -> out.add(new ActivateSteal(cf.id(), t)));
                        case BRIBE -> s.royals().forEach(r -> out.add(new ActivateBribe(cf.id(), r.id())));
                        case DIG -> {
                            for (int level = 3; level >= 1; level--) {
                                if (!s.deck(level).isEmpty()) {
                                    out.add(new ActivateDig(cf.id(), level, bestKeep(s.deck(level)), false));
                                    break; // the deck is chosen before looking at it
                                }
                            }
                        }
                        default -> {
                        }
                    }
                }
            }
            case DISCARD -> out.add(new Discard(discards(s, known)));
        }
        return out;
    }

    private static void addBuys(DuelPlayer me, DuelCard card, List<DuelMove> out) {
        if (!DuelRules.canBuy(me, card)) {
            return;
        }
        List<Token> colors = card.isJoker() ? DuelRules.jokerColors(me) : Collections.singletonList(null);
        for (Tokens payment : DuelRules.paymentOptions(me, card.cost()).stream().limit(3).toList()) {
            for (Token color : colors) {
                out.add(new Buy(card.id(), payment, color));
            }
        }
    }

    private void pendingCandidates(DuelState s, Pending p, Set<Integer> known, List<DuelMove> out) {
        List<Integer> takeable = DuelRules.cellsWhere(s, DuelRules::isTakeable);
        switch (p.kind()) {
            case TAKE_MATCHING -> {
                List<Integer> match = DuelRules.cellsWhere(s, t -> t == p.color());
                match.stream().limit(1).forEach(c -> out.add(new PickCells(List.of(c))));
                if (DuelRules.matchBonusAvailable(s)) {
                    if (match.size() >= 2) {
                        out.add(new PickCells(match.subList(0, 2)));
                    }
                    List<Integer> best = bestCells(s, takeable, known);
                    if (!best.isEmpty()) {
                        out.add(new PickCells(best.subList(0, 1)));
                    }
                }
            }
            case STEAL -> stealable(s).forEach(t -> out.add(new Steal(t)));
            case ROYAL -> s.royals().forEach(r -> out.add(new ChooseRoyal(r.id())));
            case RESERVE_ANY -> {
                for (int level = 1; level <= 3; level++) {
                    s.pyramid(level).stream().filter(Objects::nonNull)
                            .forEach(c -> out.add(new ChooseTarget(new Target.PyramidCard(c.id()))));
                    if (!s.deck(level).isEmpty()) {
                        out.add(new ChooseTarget(new Target.Deck(level)));
                    }
                }
            }
            case TAKE_GOLD -> out.add(new PickCells(DuelRules.cellsWhere(s, t -> t == Token.GOLD).subList(0, 1)));
            case TAKE_COUNTERFEITER -> {
                s.market().stream().filter(Objects::nonNull)
                        .forEach(c -> out.add(new ChooseTarget(new Target.Market(c.id()))));
                if (!s.marketDeck().isEmpty()) {
                    out.add(new ChooseTarget(new Target.MarketDeck()));
                }
            }
            case TAKE_FOUR -> {
                for (Token kind : Token.values()) {
                    List<Integer> cells = DuelRules.cellsWhere(s, t -> t == kind && DuelRules.isTakeable(t));
                    if (!cells.isEmpty()) {
                        out.add(new PickCells(cells.subList(0, Math.min(4, cells.size()))));
                    }
                }
            }
            case TAKE_THREE -> {
                List<Integer> best = bestCells(s, takeable, known);
                out.add(new PickCells(best.subList(0, Math.min(3, best.size()))));
            }
        }
    }

    private static List<Token> stealable(DuelState s) {
        Tokens t = s.opponent().tokens();
        return List.of(Token.values()).stream().filter(k -> k != Token.GOLD && t.get(k) > 0).toList();
    }

    /** Cells ordered by how much the current player wants their tokens, scarce kinds spread. */
    private static List<Integer> bestCells(DuelState s, List<Integer> cells, Set<Integer> known) {
        double[] want = tokenWants(s, s.current(), known);
        List<Integer> sorted = new ArrayList<>(cells);
        sorted.sort(Comparator.comparingDouble((Integer c) -> -want[s.cell(c).ordinal()]).thenComparingInt(c -> c));
        List<Integer> result = new ArrayList<>();
        Tokens picked = Tokens.EMPTY;
        // Prefer different kinds first, then repeats.
        for (int pass = 0; pass < 2; pass++) {
            for (int c : sorted) {
                if (!result.contains(c) && (pass == 1 || picked.get(s.cell(c)) == 0)) {
                    result.add(c);
                    picked = picked.plus(s.cell(c), 1);
                }
            }
        }
        return result;
    }

    private static int bestKeep(List<DuelCard> deck) {
        int n = Math.min(3, deck.size());
        int best = 0;
        for (int i = 1; i < n; i++) {
            if (cardWorth(deck.get(i)) > cardWorth(deck.get(best))) {
                best = i;
            }
        }
        return best;
    }

    private static double cardWorth(DuelCard c) {
        return c.points() * 10 + c.crowns() * 6 + c.bonus() * 5;
    }

    private static Tokens discards(DuelState s, Set<Integer> known) {
        DuelPlayer me = s.current();
        double[] want = tokenWants(s, me, known);
        int excess = DuelRules.excessTokens(s);
        boolean glassFree = me.has(Counterfeiter.Power.GLASS_FREE);
        Tokens hand = me.tokens();
        Tokens drop = Tokens.EMPTY;
        for (int i = 0; i < excess; i++) {
            Token worst = null;
            for (Token t : Token.values()) {
                if (hand.get(t) - drop.get(t) == 0 || (glassFree && t == Token.GLASS)) {
                    continue;
                }
                double keep = want[t.ordinal()] / (hand.get(t) - drop.get(t));
                if (worst == null || keep < want[worst.ordinal()] / (hand.get(worst) - drop.get(worst))) {
                    worst = t;
                }
            }
            drop = drop.plus(Objects.requireNonNull(worst), 1);
        }
        return drop;
    }

    // ---------------------------------------------------------------- evaluation

    /** How much the player wants one more token of each kind. */
    private static double[] tokenWants(DuelState s, DuelPlayer p, Set<Integer> known) {
        double[] want = new double[Token.values().length];
        for (Token t : Token.values()) {
            want[t.ordinal()] = 1.0;
        }
        want[Token.PEARL.ordinal()] = 2.5;
        want[Token.GOLD.ordinal()] = 3.0;
        want[Token.GLASS.ordinal()] = p.counterfeiters().stream().anyMatch(c -> c.power().isDiscount()) ? 2.0 : 1.2;
        for (DuelCard c : targets(s, p, known)) {
            Tokens owed = DuelRules.owed(p, c.cost());
            double weight = 0.3 + c.points() * 0.15 + c.crowns() * 0.1;
            for (Token t : Token.values()) {
                int missing = Math.max(0, owed.get(t) - p.tokens().get(t));
                want[t.ordinal()] += Math.min(missing, 3) * weight;
            }
        }
        return want;
    }

    /** Cards the player may aim for, among those the deciding player could see. */
    private static List<DuelCard> targets(DuelState s, DuelPlayer p, Set<Integer> known) {
        List<DuelCard> cards = new ArrayList<>();
        for (int level = 1; level <= 3; level++) {
            s.pyramid(level).stream().filter(c -> c != null && known.contains(c.id())).forEach(cards::add);
        }
        for (DuelPlayer.Reserved r : p.reserved()) {
            if (known.contains(r.card().id())) {
                cards.add(r.card());
            }
        }
        return cards;
    }

    double value(DuelState s, int me, Set<Integer> known) {
        if (s.isGameOver()) {
            return s.winner() == me ? WIN - s.turns() : -WIN + s.turns();
        }
        double mine = score(s, s.player(me), known);
        double theirs = score(s, s.player(1 - me), known);
        // The player about to move gets a small tempo bonus.
        double tempo = s.currentPlayer() == me ? 3 : -3;
        return mine - 0.85 * theirs + tempo;
    }

    private static double score(DuelState s, DuelPlayer p, Set<Integer> known) {
        int crownGoal = p.hasRoyal(Royal.Power.NINE_CROWNS) ? DuelRules.REDUCED_WIN : DuelRules.WIN_CROWNS;
        int colorGoal = p.hasRoyal(Royal.Power.NINE_POINTS_COLOR) ? DuelRules.REDUCED_WIN : DuelRules.WIN_COLOR_POINTS;
        double progress = Math.max(p.points() / (double) DuelRules.WIN_POINTS,
                Math.max(p.crowns() / (double) crownGoal, p.bestColorPoints() / (double) colorGoal));
        double v = p.points() * 6 + p.crowns() * 4 + p.bestColorPoints() * 5 + progress * progress * 90;
        Tokens bonuses = p.bonuses();
        for (Token t : Token.COLORS) {
            v += Math.min(bonuses.get(t), 6) * 4.5;
        }
        Tokens tokens = p.tokens();
        for (Token t : Token.values()) {
            double each = switch (t) {
                case GOLD -> 2.6;
                case PEARL -> 2.4;
                case GLASS -> 1.3;
                default -> 1.4;
            };
            v += tokens.get(t) * each;
        }
        v += p.privileges() * 2.2 + p.counterfeiters().size() * 5;
        // How close the best visible cards are to being bought.
        List<Double> worths = new ArrayList<>();
        for (DuelCard c : targets(s, p, known)) {
            Tokens owed = DuelRules.owed(p, c.cost());
            int missing = 0;
            for (Token t : Token.values()) {
                missing += Math.max(0, owed.get(t) - tokens.get(t));
            }
            missing = Math.max(0, missing - tokens.get(Token.GOLD));
            double turns = Math.ceil(missing / 3.0) + 1;
            double worth = c.points() * 10 + c.crowns() * 7 + c.bonus() * 5
                    + (p.colorOf(c) != null ? p.pointsOf(p.colorOf(c)) * c.points() * 0.6 : 0);
            worths.add(worth / Math.pow(turns, 1.3));
        }
        worths.sort(Comparator.reverseOrder());
        double[] w = {0.55, 0.25, 0.1};
        for (int i = 0; i < Math.min(w.length, worths.size()); i++) {
            v += w[i] * worths.get(i);
        }
        for (DuelPlayer.Reserved r : p.reserved()) {
            if (!known.contains(r.card().id())) {
                v += 3; // a card nobody could see when deciding
            }
        }
        return v;
    }
}
