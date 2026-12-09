package dev.lapidary.duel;

import dev.lapidary.core.IllegalMoveException;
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
import dev.lapidary.duel.DuelMove.Target;
import dev.lapidary.duel.DuelMove.TakeTokens;
import dev.lapidary.duel.DuelMove.UsePrivileges;
import dev.lapidary.duel.DuelState.Draft;
import dev.lapidary.duel.DuelState.Phase;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The rules of the duel and its Counterfeiters module. All methods are pure.
 *
 * <p>A turn is a series of moves: optional privileges and a refill, one mandatory action, the
 * decisions its effects call for ({@link Pending}), end-of-turn powers, and returning tokens
 * above the limit. Then the victory conditions are checked for the player whose turn ends.
 */
public final class DuelRules {

    public static final int WIN_POINTS = 20;
    public static final int WIN_CROWNS = 10;
    public static final int WIN_COLOR_POINTS = 10;
    /** The lowered thresholds of two Counterfeiters royals. */
    public static final int REDUCED_WIN = 9;
    public static final int MAX_TOKENS = 10;
    public static final int MAX_RESERVED = 3;
    public static final int LARGE_RESERVED = 5;
    public static final List<Integer> ROYAL_CROWNS = List.of(3, 6);
    private static final int[][] DIRECTIONS = {{0, 1}, {1, 0}, {1, 1}, {1, -1}};

    private DuelRules() {
    }

    // ---------------------------------------------------------------- board queries

    public static boolean isTakeable(Token token) {
        return token != null && token != Token.GOLD;
    }

    public static List<Integer> cellsWhere(DuelState s, Predicate<Token> test) {
        List<Integer> cells = new ArrayList<>();
        for (int i = 0; i < DuelState.CELLS; i++) {
            if (s.cell(i) != null && test.test(s.cell(i))) {
                cells.add(i);
            }
        }
        return cells;
    }

    /** Whether 1 to 3 distinct cells are adjacent in one row, column or diagonal. */
    public static boolean isLine(List<Integer> cells) {
        if (cells.isEmpty() || cells.size() > 3 || new HashSet<>(cells).size() != cells.size()) {
            return false;
        }
        for (int c : cells) {
            if (c < 0 || c >= DuelState.CELLS) {
                return false;
            }
        }
        List<Integer> sorted = cells.stream().sorted().toList();
        if (sorted.size() == 1) {
            return true;
        }
        int dr = sorted.get(1) / DuelState.SIZE - sorted.get(0) / DuelState.SIZE;
        int dc = sorted.get(1) % DuelState.SIZE - sorted.get(0) % DuelState.SIZE;
        boolean direction = Arrays.stream(DIRECTIONS).anyMatch(d -> d[0] == dr && d[1] == dc);
        if (!direction) {
            return false;
        }
        for (int i = 1; i < sorted.size(); i++) {
            int r = sorted.get(i) / DuelState.SIZE - sorted.get(i - 1) / DuelState.SIZE;
            int c = sorted.get(i) % DuelState.SIZE - sorted.get(i - 1) % DuelState.SIZE;
            if (r != dr || c != dc) {
                return false;
            }
        }
        return true;
    }

    /** Every line of takeable tokens the take action allows. */
    public static List<List<Integer>> lines(DuelState s) {
        List<List<Integer>> lines = new ArrayList<>();
        int n = DuelState.SIZE;
        for (int cell = 0; cell < DuelState.CELLS; cell++) {
            if (!isTakeable(s.cell(cell))) {
                continue;
            }
            lines.add(List.of(cell));
            int r = cell / n;
            int c = cell % n;
            for (int[] d : DIRECTIONS) {
                List<Integer> line = new ArrayList<>(List.of(cell));
                for (int k = 1; k < 3; k++) {
                    int rr = r + d[0] * k;
                    int cc = c + d[1] * k;
                    if (rr < 0 || rr >= n || cc < 0 || cc >= n || !isTakeable(s.cell(rr * n + cc))) {
                        break;
                    }
                    line.add(rr * n + cc);
                    lines.add(List.copyOf(line));
                }
            }
        }
        return lines;
    }

    // ---------------------------------------------------------------- player queries

    public static int reserveLimit(DuelPlayer p) {
        return p.has(Counterfeiter.Power.LARGE_RESERVE) ? LARGE_RESERVED : MAX_RESERVED;
    }

    /** Tokens that count against the limit: all of them, but glassware with a Glass Hoarder. */
    public static int countedTokens(DuelPlayer p) {
        return p.tokens().total() - (p.has(Counterfeiter.Power.GLASS_FREE) ? p.tokens().get(Token.GLASS) : 0);
    }

    public static int excessTokens(DuelState s) {
        return Math.max(0, countedTokens(s.current()) - MAX_TOKENS);
    }

    /** Whether the player meets a victory condition. */
    public static boolean wins(DuelPlayer p) {
        return victory(p).isPresent();
    }

    /** The victory condition the player meets, described, if any. */
    public static Optional<String> victory(DuelPlayer p) {
        int crowns = p.hasRoyal(Royal.Power.NINE_CROWNS) ? REDUCED_WIN : WIN_CROWNS;
        int color = p.hasRoyal(Royal.Power.NINE_POINTS_COLOR) ? REDUCED_WIN : WIN_COLOR_POINTS;
        if (p.points() >= WIN_POINTS) {
            return Optional.of(p.points() + " prestige points");
        }
        if (p.crowns() >= crowns) {
            return Optional.of(p.crowns() + " crowns");
        }
        for (Token t : Token.COLORS) {
            if (p.pointsOf(t) >= color) {
                return Optional.of(p.pointsOf(t) + " points on " + t.displayName() + " cards");
            }
        }
        return Optional.empty();
    }

    /** What still has to be paid for a cost after the player's bonuses. */
    public static Tokens owed(DuelPlayer p, Tokens cost) {
        Tokens bonuses = p.bonuses();
        Tokens owed = cost;
        for (Token t : Token.COLORS) {
            owed = owed.with(t, Math.max(0, cost.get(t) - bonuses.get(t)));
        }
        return owed;
    }

    /**
     * Every way the player may pay a cost: bonuses first, then the glassware discounts of their
     * counterfeiters in any combination, then their own tokens, gold covering the rest.
     */
    public static Set<Tokens> payments(DuelPlayer p, Tokens cost) {
        Tokens owed = owed(p, cost);
        int[] need = new int[Token.values().length];
        for (Token t : Token.values()) {
            need[t.ordinal()] = owed.get(t);
        }
        List<Counterfeiter> discounts = p.counterfeiters().stream().filter(c -> c.power().isDiscount()).toList();
        Set<Tokens> out = new LinkedHashSet<>();
        enumerate(p.tokens(), need, 0, discounts, 0, out);
        return out;
    }

    private static void enumerate(Tokens hand, int[] need, int glass, List<Counterfeiter> discounts, int index, Set<Tokens> out) {
        if (index == discounts.size()) {
            settle(hand, need, glass).ifPresent(out::add);
            return;
        }
        enumerate(hand, need, glass, discounts, index + 1, out);
        Counterfeiter cf = discounts.get(index);
        switch (cf.power()) {
            case DISCOUNT_COLOR -> {
                int c = cf.color().ordinal();
                for (int g = 1; g <= 2; g++) {
                    if (need[c] > 2 * (g - 1)) {
                        int[] next = need.clone();
                        next[c] = Math.max(0, need[c] - 2 * g);
                        enumerate(hand, next, glass + g, discounts, index + 1, out);
                    }
                }
            }
            case DISCOUNT_ANY -> {
                for (Token a : Token.COLORS) {
                    if (need[a.ordinal()] == 0) {
                        continue;
                    }
                    int[] one = need.clone();
                    one[a.ordinal()]--;
                    enumerate(hand, one, glass + 1, discounts, index + 1, out);
                    for (Token b : Token.COLORS) {
                        if (b.ordinal() >= a.ordinal() && one[b.ordinal()] > 0) {
                            int[] two = one.clone();
                            two[b.ordinal()]--;
                            enumerate(hand, two, glass + 2, discounts, index + 1, out);
                        }
                    }
                }
            }
            case DISCOUNT_THREE -> {
                for (Token a : Token.COLORS) {
                    if (need[a.ordinal()] > 0) {
                        int[] next = need.clone();
                        next[a.ordinal()] = Math.max(0, need[a.ordinal()] - 3);
                        enumerate(hand, next, glass + 2, discounts, index + 1, out);
                    }
                }
            }
            case DISCOUNT_PEARL -> {
                if (need[Token.PEARL.ordinal()] > 0) {
                    int[] next = need.clone();
                    next[Token.PEARL.ordinal()]--;
                    enumerate(hand, next, glass + 1, discounts, index + 1, out);
                }
            }
            default -> throw new IllegalStateException("not a discount: " + cf.power());
        }
    }

    /** Pays what is owed (plus glassware for powers) with own tokens first, gold for the rest. */
    private static Optional<Tokens> settle(Tokens hand, int[] need, int abilityGlass) {
        Tokens pay = Tokens.EMPTY;
        int gold = 0;
        for (Token t : Token.values()) {
            if (t == Token.GOLD) {
                continue;
            }
            int n = need[t.ordinal()] + (t == Token.GLASS ? abilityGlass : 0);
            int use = Math.min(n, hand.get(t));
            pay = pay.plus(t, use);
            gold += n - use;
        }
        if (gold > hand.get(Token.GOLD)) {
            return Optional.empty();
        }
        return Optional.of(pay.plus(Token.GOLD, gold));
    }

    /** Payments no other payment improves on, cheapest in gold first. */
    public static List<Tokens> paymentOptions(DuelPlayer p, Tokens cost) {
        Set<Tokens> all = payments(p, cost);
        List<Tokens> minimal = new ArrayList<>();
        for (Tokens pay : all) {
            boolean dominated = all.stream().anyMatch(q -> !q.equals(pay) && pay.covers(q));
            if (!dominated) {
                minimal.add(pay);
            }
        }
        minimal.sort(Comparator.comparingInt((Tokens t) -> t.get(Token.GOLD))
                .thenComparingInt(t -> t.get(Token.GLASS))
                .thenComparingInt(Tokens::total)
                .thenComparing(Tokens::encode));
        return minimal;
    }

    public static boolean canBuy(DuelPlayer p, DuelCard card) {
        return (!card.isJoker() || p.bonuses().total() > 0) && !payments(p, card.cost()).isEmpty();
    }

    public static boolean canBuy(DuelPlayer p, Counterfeiter cf) {
        return !payments(p, cf.cost()).isEmpty();
    }

    /** Colours a joker may copy: those the player has a bonus of. */
    public static List<Token> jokerColors(DuelPlayer p) {
        Tokens b = p.bonuses();
        return Token.COLORS.stream().filter(t -> b.get(t) > 0).toList();
    }

    // ---------------------------------------------------------------- turn queries

    private static boolean inMain(DuelState s) {
        return !s.isGameOver() && s.pending().isEmpty() && s.phase() == Phase.MAIN;
    }

    public static boolean canUsePrivileges(DuelState s) {
        return inMain(s) && !s.privilegesUsed() && !s.replenished() && s.current().privileges() > 0
                && !cellsWhere(s, DuelRules::isTakeable).isEmpty();
    }

    /** 1 when the current player's Forged Charter still gives an extra token this turn. */
    public static int privilegeBonus(DuelState s) {
        return s.current().counterfeiters(Counterfeiter.Power.DOUBLE_PRIVILEGE).stream()
                .anyMatch(c -> !s.usedCounterfeiters().contains(c.id())) ? 1 : 0;
    }

    public static boolean canReplenish(DuelState s) {
        return inMain(s) && !s.replenished() && s.bag().total() > 0;
    }

    public static boolean canReserve(DuelState s) {
        DuelPlayer p = s.current();
        return inMain(s) && !cellsWhere(s, t -> t == Token.GOLD).isEmpty()
                && p.reserved().size() < reserveLimit(p) && hasReservable(s);
    }

    private static boolean hasReservable(DuelState s) {
        for (int level = 1; level <= 3; level++) {
            if (!s.deck(level).isEmpty() || s.pyramid(level).stream().anyMatch(c -> c != null)) {
                return true;
            }
        }
        return false;
    }

    /** Whether any of the three (four with Counterfeiters) mandatory actions is possible. */
    public static boolean hasMandatoryAction(DuelState s) {
        if (!cellsWhere(s, DuelRules::isTakeable).isEmpty()) {
            return true;
        }
        if (canReserve(s)) {
            return true;
        }
        DuelPlayer p = s.current();
        for (int level = 1; level <= 3; level++) {
            for (DuelCard c : s.pyramid(level)) {
                if (c != null && canBuy(p, c)) {
                    return true;
                }
            }
        }
        if (p.reserved().stream().anyMatch(r -> canBuy(p, r.card()))) {
            return true;
        }
        return s.market().stream().anyMatch(cf -> cf != null && canBuy(p, cf));
    }

    /** A player with no mandatory action must refill the board first, if the bag allows. */
    public static boolean mustReplenish(DuelState s) {
        return canReplenish(s) && !hasMandatoryAction(s);
    }

    public static boolean canPass(DuelState s) {
        return inMain(s) && !hasMandatoryAction(s) && !canReplenish(s);
    }

    public static boolean matchBonusAvailable(DuelState s) {
        return s.current().counterfeiters(Counterfeiter.Power.MATCH_BONUS).stream()
                .anyMatch(c -> !s.usedCounterfeiters().contains(c.id()));
    }

    /** Whether a pending effect leaves the player any choice; if not it is skipped. */
    public static boolean hasOptions(DuelState s, Pending p) {
        DuelPlayer me = s.current();
        return switch (p.kind()) {
            case TAKE_MATCHING -> !cellsWhere(s, t -> t == p.color()).isEmpty()
                    || (matchBonusAvailable(s) && !cellsWhere(s, DuelRules::isTakeable).isEmpty());
            case STEAL -> s.opponent().tokens().total() - s.opponent().tokens().get(Token.GOLD) > 0;
            case ROYAL -> !s.royals().isEmpty();
            case RESERVE_ANY -> me.reserved().size() < reserveLimit(me) && hasReservable(s);
            case TAKE_GOLD -> !cellsWhere(s, t -> t == Token.GOLD).isEmpty();
            case TAKE_COUNTERFEITER -> s.market().stream().anyMatch(c -> c != null) || !s.marketDeck().isEmpty();
            case TAKE_FOUR, TAKE_THREE -> !cellsWhere(s, DuelRules::isTakeable).isEmpty();
        };
    }

    /** Counterfeiters whose end-of-turn power the current player can use now. */
    public static List<Counterfeiter> activatable(DuelState s) {
        if (s.isGameOver() || !s.pending().isEmpty() || s.phase() != Phase.END) {
            return List.of();
        }
        DuelPlayer p = s.current();
        int glass = p.tokens().get(Token.GLASS) + p.tokens().get(Token.GOLD);
        List<Counterfeiter> result = new ArrayList<>();
        for (Counterfeiter cf : p.counterfeiters()) {
            if (s.usedCounterfeiters().contains(cf.id())) {
                continue;
            }
            boolean ok = switch (cf.power()) {
                case EXTRA_TURN -> glass >= 1 && p.privileges() > 0;
                case STEAL -> glass >= 1 && p.privileges() > 0
                        && s.opponent().tokens().total() - s.opponent().tokens().get(Token.GOLD) > 0;
                case BRIBE -> glass >= 1 + p.royals().size() && !s.royals().isEmpty();
                case DIG -> glass >= 2 && p.reserved().size() < reserveLimit(p)
                        && (!s.deck(1).isEmpty() || !s.deck(2).isEmpty() || !s.deck(3).isEmpty());
                default -> false;
            };
            if (ok) {
                result.add(cf);
            }
        }
        return result;
    }

    /** Explains why a move is illegal, or empty if it is legal. */
    public static Optional<String> check(DuelState s, DuelMove move) {
        try {
            apply(s, move);
            return Optional.empty();
        } catch (IllegalMoveException e) {
            return Optional.of(e.getMessage());
        }
    }

    // ---------------------------------------------------------------- resolution

    /** Applies one move and resolves everything that follows until a decision is needed. */
    public static DuelState apply(DuelState s, DuelMove move) {
        if (s.isGameOver()) {
            throw new IllegalMoveException("The game is over.");
        }
        Draft d = s.draft();
        d.moves++;
        if (!s.pending().isEmpty()) {
            Pending p = d.pending.removeFirst();
            resolve(d, p, move);
        } else {
            switch (s.phase()) {
                case MAIN -> main(s, d, move);
                case END -> end(s, d, move);
                case DISCARD -> {
                    if (!(move instanceof Discard(Tokens tokens))) {
                        throw new IllegalMoveException("Return tokens down to " + MAX_TOKENS + ".");
                    }
                    discard(s, d, tokens);
                }
            }
        }
        advance(d);
        return d.freeze();
    }

    private static void main(DuelState s, Draft d, DuelMove move) {
        switch (move) {
            case UsePrivileges(int count, List<Integer> cells) -> usePrivileges(s, d, count, cells);
            case Replenish() -> {
                if (!canReplenish(s)) {
                    throw new IllegalMoveException(s.replenished() ? "The board was already refilled this turn."
                            : "The bag is empty.");
                }
                d.fillBoard();
                gainPrivilege(d, 1 - d.currentPlayer);
                d.replenished = true;
                d.privilegesUsed = true;
            }
            case TakeTokens(List<Integer> cells) -> {
                requireMandatory(s, mustReplenish(s));
                takeLine(d, cells);
                d.phase = Phase.END;
            }
            case Reserve(int goldCell, List<Target> targets) -> {
                requireMandatory(s, mustReplenish(s));
                reserve(s, d, goldCell, targets);
                d.phase = Phase.END;
            }
            case Buy(int cardId, Tokens payment, Token jokerColor) -> {
                requireMandatory(s, mustReplenish(s));
                buy(d, cardId, payment, jokerColor);
                d.phase = Phase.END;
            }
            case BuyCounterfeiter(int id, Tokens payment) -> {
                requireMandatory(s, mustReplenish(s));
                buyCounterfeiter(d, id, payment);
                d.phase = Phase.END;
            }
            case Pass() -> {
                if (!canPass(s)) {
                    throw new IllegalMoveException(mustReplenish(s)
                            ? "Refill the board first: you have no other action."
                            : "You may only pass when no action is possible.");
                }
                d.phase = Phase.END;
            }
            default -> throw new IllegalMoveException("Take your optional actions, then your mandatory action.");
        }
    }

    private static void requireMandatory(DuelState s, boolean mustReplenish) {
        if (mustReplenish) {
            throw new IllegalMoveException("Refill the board first: you have no other action.");
        }
    }

    private static void end(DuelState s, Draft d, DuelMove move) {
        switch (move) {
            case EndTurn() -> d.phase = Phase.DISCARD;
            case ActivateExtraTurn(int id) -> {
                Counterfeiter cf = activation(s, id, Counterfeiter.Power.EXTRA_TURN);
                payGlass(d, 1);
                returnPrivilege(d);
                d.extraTurn = true;
                d.usedCounterfeiters.add(cf.id());
            }
            case ActivateSteal(int id, Token token) -> {
                Counterfeiter cf = activation(s, id, Counterfeiter.Power.STEAL);
                payGlass(d, 1);
                returnPrivilege(d);
                steal(d, token);
                d.usedCounterfeiters.add(cf.id());
            }
            case ActivateBribe(int id, int royalId) -> {
                Counterfeiter cf = activation(s, id, Counterfeiter.Power.BRIBE);
                payGlass(d, 1 + d.current().royals().size());
                d.usedCounterfeiters.add(cf.id());
                takeRoyal(d, royalId, true);
            }
            case ActivateDig(int id, int level, int keep, boolean swap) -> {
                Counterfeiter cf = activation(s, id, Counterfeiter.Power.DIG);
                if (level < 1 || level > 3 || d.decks.get(level - 1).isEmpty()) {
                    throw new IllegalMoveException("Choose a deck with cards in it.");
                }
                payGlass(d, 2);
                List<DuelCard> deck = d.decks.get(level - 1);
                int n = Math.min(3, deck.size());
                if (keep < 0 || keep >= n) {
                    throw new IllegalMoveException("Keep one of the cards you looked at.");
                }
                List<DuelCard> top = new ArrayList<>(deck.subList(0, n));
                deck.subList(0, n).clear();
                DuelCard kept = top.remove(keep);
                if (swap) {
                    top = top.reversed();
                }
                deck.addAll(top);
                d.setCurrent(d.current().withReserved(kept, true));
                d.usedCounterfeiters.add(cf.id());
            }
            default -> throw new IllegalMoveException("Use an end-of-turn power or end your turn.");
        }
    }

    private static Counterfeiter activation(DuelState s, int id, Counterfeiter.Power power) {
        Counterfeiter cf = s.current().counterfeiters().stream().filter(c -> c.id() == id).findFirst()
                .orElseThrow(() -> new IllegalMoveException("You do not own that counterfeiter."));
        if (cf.power() != power) {
            throw new IllegalMoveException(cf.name() + " does not have that power.");
        }
        if (!activatable(s).contains(cf)) {
            throw new IllegalMoveException("You cannot use " + cf.name() + " now.");
        }
        return cf;
    }

    private static void usePrivileges(DuelState s, Draft d, int count, List<Integer> cells) {
        if (!canUsePrivileges(s)) {
            throw new IllegalMoveException("You cannot use privileges now.");
        }
        DuelPlayer p = d.current();
        if (count < 1 || count > p.privileges()) {
            throw new IllegalMoveException("You hold " + p.privileges() + " privilege" + (p.privileges() == 1 ? "" : "s") + ".");
        }
        int bonus = privilegeBonus(s);
        if (cells.size() < count || cells.size() > count + bonus) {
            throw new IllegalMoveException("Take " + count + (bonus > 0 ? " or " + (count + 1) : "")
                    + " token" + (count + bonus == 1 ? "" : "s") + " for " + count + " privilege" + (count == 1 ? "" : "s") + ".");
        }
        Tokens taken = takeCells(d, cells, DuelRules::isTakeable, "Privileges take gems, pearls or glassware, not gold.");
        if (cells.size() > count) {
            d.current().counterfeiters(Counterfeiter.Power.DOUBLE_PRIVILEGE).stream()
                    .filter(c -> !s.usedCounterfeiters().contains(c.id()))
                    .findFirst().ifPresent(c -> d.usedCounterfeiters.add(c.id()));
        }
        DuelPlayer after = d.current();
        d.setCurrent(after.withTokens(after.tokens().plus(taken)).withPrivileges(after.privileges() - count));
        d.privilegesUsed = true;
    }

    private static void takeLine(Draft d, List<Integer> cells) {
        if (!isLine(cells)) {
            throw new IllegalMoveException("Take 1 to 3 adjacent tokens in one row, column or diagonal.");
        }
        Tokens taken = takeCells(d, cells, DuelRules::isTakeable, "Gold cannot be taken that way, and the line may have no gaps.");
        d.setCurrent(d.current().withTokens(d.current().tokens().plus(taken)));
        boolean triple = Arrays.stream(Token.values()).anyMatch(t -> taken.get(t) == 3);
        if (triple || taken.get(Token.PEARL) == 2) {
            gainPrivilege(d, 1 - d.currentPlayer);
        }
    }

    /** Removes tokens from cells, checking each one; returns what was taken. */
    private static Tokens takeCells(Draft d, List<Integer> cells, Predicate<Token> allowed, String error) {
        if (new HashSet<>(cells).size() != cells.size()) {
            throw new IllegalMoveException("Each token can be taken once.");
        }
        Tokens taken = Tokens.EMPTY;
        for (int cell : cells) {
            if (cell < 0 || cell >= DuelState.CELLS) {
                throw new IllegalMoveException("There is no such space.");
            }
            Token t = d.board.get(cell);
            if (t == null || !allowed.test(t)) {
                throw new IllegalMoveException(t == null ? "That space is empty." : error);
            }
            d.board.set(cell, null);
            taken = taken.plus(t, 1);
        }
        return taken;
    }

    private static void reserve(DuelState s, Draft d, int goldCell, List<Target> targets) {
        DuelPlayer p = d.current();
        int max = p.has(Counterfeiter.Power.LARGE_RESERVE) ? 2 : 1;
        if (targets.isEmpty() || targets.size() > max) {
            throw new IllegalMoveException(max == 1 ? "Reserve one card." : "Reserve one or two cards.");
        }
        if (p.reserved().size() + targets.size() > reserveLimit(p)) {
            throw new IllegalMoveException("You may not hold more than " + reserveLimit(p) + " reserved cards.");
        }
        if (goldCell < 0 || goldCell >= DuelState.CELLS || s.cell(goldCell) != Token.GOLD) {
            throw new IllegalMoveException("Choose a gold token on the board.");
        }
        d.board.set(goldCell, null);
        d.setCurrent(p.withTokens(p.tokens().plus(Token.GOLD, 1)));
        for (Target t : targets) {
            reserveTarget(d, t);
        }
    }

    private static void reserveTarget(Draft d, Target target) {
        switch (target) {
            case Target.PyramidCard(int id) -> {
                DuelCard card = takeFromPyramid(d, id)
                        .orElseThrow(() -> new IllegalMoveException("That card is not in the pyramid."));
                d.setCurrent(d.current().withReserved(card, false));
            }
            case Target.Deck(int level) -> {
                if (level < 1 || level > 3 || d.decks.get(level - 1).isEmpty()) {
                    throw new IllegalMoveException("That deck is empty.");
                }
                d.setCurrent(d.current().withReserved(d.decks.get(level - 1).removeFirst(), true));
            }
            default -> throw new IllegalMoveException("Counterfeiters cannot be reserved.");
        }
    }

    private static Optional<DuelCard> takeFromPyramid(Draft d, int id) {
        for (int level = 1; level <= 3; level++) {
            List<DuelCard> row = d.pyramid.get(level - 1);
            for (int i = 0; i < row.size(); i++) {
                DuelCard c = row.get(i);
                if (c != null && c.id() == id) {
                    List<DuelCard> deck = d.decks.get(level - 1);
                    row.set(i, deck.isEmpty() ? null : deck.removeFirst());
                    return Optional.of(c);
                }
            }
        }
        return Optional.empty();
    }

    private static void buy(Draft d, int cardId, Tokens payment, Token jokerColor) {
        DuelPlayer p = d.current();
        Optional<DuelPlayer.Reserved> reserved = p.reservation(cardId);
        DuelCard card = reserved.isPresent() ? reserved.get().card()
                : takeFromPyramid(d, cardId).orElseThrow(() ->
                new IllegalMoveException("That card is not in the pyramid or your reserve."));
        if (card.isJoker()) {
            if (jokerColor == null || !jokerColor.isColor() || p.bonuses().get(jokerColor) == 0) {
                throw new IllegalMoveException(p.bonuses().total() == 0
                        ? "You need a card with a bonus to buy " + card.name() + "."
                        : "Choose a colour you have a bonus of for " + card.name() + ".");
            }
        } else if (jokerColor != null) {
            throw new IllegalMoveException(card.name() + " has a colour of its own.");
        }
        if (!payments(p, card.cost()).contains(payment)) {
            throw new IllegalMoveException("That is not a way to pay for " + card.name() + ".");
        }
        int crowns = p.crowns();
        d.bag = d.bag.plus(payment);
        d.setCurrent(p.withTokens(p.tokens().minus(payment)).withCard(card, jokerColor));
        switch (card.ability()) {
            case EXTRA_TURN -> d.extraTurn = true;
            case TAKE_TOKEN -> d.pending.add(new Pending(Pending.Kind.TAKE_MATCHING, card.color()));
            case PRIVILEGE -> gainPrivilege(d, d.currentPlayer);
            case STEAL -> d.pending.add(Pending.of(Pending.Kind.STEAL));
            case JOKER, NONE -> {
            }
        }
        crownsGained(d, crowns);
    }

    private static void buyCounterfeiter(Draft d, int id, Tokens payment) {
        if (!d.counterfeiters) {
            throw new IllegalMoveException("This duel has no counterfeiters.");
        }
        int slot = -1;
        for (int i = 0; i < d.market.size(); i++) {
            if (d.market.get(i) != null && d.market.get(i).id() == id) {
                slot = i;
            }
        }
        if (slot < 0) {
            throw new IllegalMoveException("That counterfeiter is not for sale.");
        }
        Counterfeiter cf = d.market.get(slot);
        DuelPlayer p = d.current();
        if (!payments(p, cf.cost()).contains(payment)) {
            throw new IllegalMoveException("That is not a way to pay for " + cf.name() + ".");
        }
        int crowns = p.crowns();
        d.bag = d.bag.plus(payment);
        d.setCurrent(p.withTokens(p.tokens().minus(payment)).withCounterfeiter(cf));
        d.market.set(slot, d.marketDeck.isEmpty() ? null : d.marketDeck.removeFirst());
        crownsGained(d, crowns);
    }

    private static void crownsGained(Draft d, int before) {
        int after = d.current().crowns();
        for (int threshold : ROYAL_CROWNS) {
            if (before < threshold && after >= threshold) {
                d.pending.add(Pending.of(Pending.Kind.ROYAL));
            }
        }
    }

    private static void resolve(Draft d, Pending p, DuelMove move) {
        DuelState s = d.freeze();
        switch (p.kind()) {
            case TAKE_MATCHING -> takeMatching(s, d, p.color(), cells(move));
            case STEAL -> {
                if (!(move instanceof Steal(Token token))) {
                    throw new IllegalMoveException("Choose a token to take from your opponent.");
                }
                steal(d, token);
            }
            case ROYAL -> {
                if (!(move instanceof ChooseRoyal(int id))) {
                    throw new IllegalMoveException("Choose a royal card.");
                }
                takeRoyal(d, id, false);
            }
            case RESERVE_ANY -> {
                if (!(move instanceof ChooseTarget(Target target))
                        || target instanceof Target.Market || target instanceof Target.MarketDeck) {
                    throw new IllegalMoveException("Choose a card from the pyramid or a deck to reserve.");
                }
                reserveTarget(d, target);
            }
            case TAKE_GOLD -> {
                List<Integer> cells = cells(move);
                if (cells.size() != 1) {
                    throw new IllegalMoveException("Take one gold token.");
                }
                Tokens taken = takeCells(d, cells, t -> t == Token.GOLD, "Choose a gold token.");
                d.setCurrent(d.current().withTokens(d.current().tokens().plus(taken)));
            }
            case TAKE_COUNTERFEITER -> {
                if (!(move instanceof ChooseTarget(Target target))) {
                    throw new IllegalMoveException("Choose a counterfeiter to take.");
                }
                takeCounterfeiterFree(d, target);
            }
            case TAKE_FOUR -> {
                List<Integer> cells = cells(move);
                if (cells.size() > 4) {
                    throw new IllegalMoveException("Take up to 4 tokens.");
                }
                Tokens taken = takeCells(d, cells, DuelRules::isTakeable, "Gold cannot be taken.");
                if (Arrays.stream(Token.values()).filter(t -> taken.get(t) > 0).count() > 1) {
                    throw new IllegalMoveException("The tokens must all be of one kind.");
                }
                d.setCurrent(d.current().withTokens(d.current().tokens().plus(taken)));
            }
            case TAKE_THREE -> {
                List<Integer> cells = cells(move);
                if (cells.size() > 3) {
                    throw new IllegalMoveException("Take up to 3 tokens.");
                }
                Tokens taken = takeCells(d, cells, DuelRules::isTakeable, "Gold cannot be taken.");
                d.setCurrent(d.current().withTokens(d.current().tokens().plus(taken)));
            }
        }
    }

    private static List<Integer> cells(DuelMove move) {
        if (!(move instanceof PickCells(List<Integer> cells))) {
            throw new IllegalMoveException("Choose tokens on the board.");
        }
        return cells;
    }

    private static void takeMatching(DuelState s, Draft d, Token color, List<Integer> cells) {
        boolean bonus = matchBonusAvailable(s);
        boolean allMatch = cells.stream().allMatch(c -> c >= 0 && c < DuelState.CELLS && s.cell(c) == color);
        boolean normal = cells.size() == 1 && allMatch;
        boolean two = bonus && cells.size() == 2 && allMatch;
        boolean any = bonus && cells.size() == 1 && !allMatch;
        if (!normal && !two && !any) {
            throw new IllegalMoveException(bonus
                    ? "Take 1 or 2 " + color.displayName() + " tokens, or 1 other non-gold token."
                    : "Take 1 " + color.displayName() + " token.");
        }
        Tokens taken = takeCells(d, cells, DuelRules::isTakeable, "Gold cannot be taken.");
        if (two || any) {
            s.current().counterfeiters(Counterfeiter.Power.MATCH_BONUS).stream()
                    .filter(c -> !s.usedCounterfeiters().contains(c.id()))
                    .findFirst().ifPresent(c -> d.usedCounterfeiters.add(c.id()));
        }
        d.setCurrent(d.current().withTokens(d.current().tokens().plus(taken)));
    }

    private static void steal(Draft d, Token token) {
        DuelPlayer other = d.opponent();
        if (token == Token.GOLD) {
            throw new IllegalMoveException("Gold cannot be taken from your opponent.");
        }
        if (other.tokens().get(token) == 0) {
            throw new IllegalMoveException("Your opponent has no " + token.displayName() + ".");
        }
        d.setOpponent(other.withTokens(other.tokens().plus(token, -1)));
        d.setCurrent(d.current().withTokens(d.current().tokens().plus(token, 1)));
    }

    private static void takeRoyal(Draft d, int royalId, boolean replace) {
        int index = -1;
        for (int i = 0; i < d.royals.size(); i++) {
            if (d.royals.get(i).id() == royalId) {
                index = i;
            }
        }
        if (index < 0) {
            throw new IllegalMoveException("That royal is not available.");
        }
        Royal royal = d.royals.remove(index);
        if (replace && !d.royalDeck.isEmpty()) {
            d.royals.add(index, d.royalDeck.removeFirst());
        }
        d.setCurrent(d.current().withRoyal(royal));
        switch (royal.power()) {
            case NONE, NINE_POINTS_COLOR, NINE_CROWNS -> {
            }
            case PRIVILEGE -> gainPrivilege(d, d.currentPlayer);
            case EXTRA_TURN -> d.extraTurn = true;
            case STEAL -> d.pending.addFirst(Pending.of(Pending.Kind.STEAL));
            case RESERVE_ANY -> d.pending.addFirst(Pending.of(Pending.Kind.RESERVE_ANY));
            case TAKE_GOLD -> d.pending.addFirst(Pending.of(Pending.Kind.TAKE_GOLD));
            case TAKE_COUNTERFEITER -> d.pending.addFirst(Pending.of(Pending.Kind.TAKE_COUNTERFEITER));
            case TAKE_FOUR -> d.pending.addFirst(Pending.of(Pending.Kind.TAKE_FOUR));
            case TAKE_THREE -> d.pending.addFirst(Pending.of(Pending.Kind.TAKE_THREE));
            case TAKE_TWO_RANDOM -> {
                for (int i = 0; i < 2; i++) {
                    Token t = d.drawFromBag();
                    if (t != null) {
                        d.setCurrent(d.current().withTokens(d.current().tokens().plus(t, 1)));
                    }
                }
            }
        }
    }

    private static void takeCounterfeiterFree(Draft d, Target target) {
        Counterfeiter cf;
        switch (target) {
            case Target.Market(int id) -> {
                int slot = -1;
                for (int i = 0; i < d.market.size(); i++) {
                    if (d.market.get(i) != null && d.market.get(i).id() == id) {
                        slot = i;
                    }
                }
                if (slot < 0) {
                    throw new IllegalMoveException("That counterfeiter is not face up.");
                }
                cf = d.market.get(slot);
                d.market.set(slot, d.marketDeck.isEmpty() ? null : d.marketDeck.removeFirst());
            }
            case Target.MarketDeck() -> {
                if (d.marketDeck.isEmpty()) {
                    throw new IllegalMoveException("The counterfeiter deck is empty.");
                }
                cf = d.marketDeck.removeFirst();
            }
            default -> throw new IllegalMoveException("Choose a face-up counterfeiter or the top of their deck.");
        }
        int crowns = d.current().crowns();
        d.setCurrent(d.current().withCounterfeiter(cf));
        crownsGained(d, crowns);
    }

    /** The player takes a privilege: from above the board, else from the opponent. */
    static void gainPrivilege(Draft d, int seat) {
        DuelPlayer me = d.players.get(seat);
        DuelPlayer other = d.players.get(1 - seat);
        if (me.privileges() >= DuelState.PRIVILEGES) {
            return;
        }
        int table = DuelState.PRIVILEGES - me.privileges() - other.privileges();
        if (table == 0) {
            d.players.set(1 - seat, other.withPrivileges(other.privileges() - 1));
        }
        d.players.set(seat, me.withPrivileges(me.privileges() + 1));
    }

    private static void returnPrivilege(Draft d) {
        if (d.current().privileges() == 0) {
            throw new IllegalMoveException("You need a privilege to return.");
        }
        d.setCurrent(d.current().withPrivileges(d.current().privileges() - 1));
    }

    /** Pays glassware for a power; gold stands in for missing glassware. */
    private static void payGlass(Draft d, int amount) {
        DuelPlayer p = d.current();
        int glass = Math.min(amount, p.tokens().get(Token.GLASS));
        int gold = amount - glass;
        if (gold > p.tokens().get(Token.GOLD)) {
            throw new IllegalMoveException("You need " + amount + " glassware (or gold).");
        }
        Tokens paid = Tokens.of(Token.GLASS, glass).plus(Token.GOLD, gold);
        d.bag = d.bag.plus(paid);
        d.setCurrent(p.withTokens(p.tokens().minus(paid)));
    }

    private static void discard(DuelState s, Draft d, Tokens tokens) {
        int excess = excessTokens(s);
        DuelPlayer p = d.current();
        if (!tokens.isNonNegative() || tokens.total() != excess) {
            throw new IllegalMoveException("Return exactly " + excess + " token" + (excess == 1 ? "" : "s") + ".");
        }
        if (!p.tokens().covers(tokens)) {
            throw new IllegalMoveException("You cannot return tokens you do not hold.");
        }
        if (p.has(Counterfeiter.Power.GLASS_FREE) && tokens.get(Token.GLASS) > 0) {
            throw new IllegalMoveException("Your glassware does not count against the limit.");
        }
        d.bag = d.bag.plus(tokens);
        d.setCurrent(p.withTokens(p.tokens().minus(tokens)));
    }

    /** Skips pending effects without options and ends the turn once nothing is left to decide. */
    private static void advance(Draft d) {
        while (d.winner < 0) {
            if (!d.pending.isEmpty()) {
                if (hasOptions(d.freeze(), d.pending.getFirst())) {
                    return;
                }
                d.pending.removeFirst();
                continue;
            }
            switch (d.phase) {
                case MAIN -> {
                    return;
                }
                case END -> {
                    if (!activatable(d.freeze()).isEmpty()) {
                        return;
                    }
                    d.phase = Phase.DISCARD;
                }
                case DISCARD -> {
                    if (excessTokens(d.freeze()) > 0) {
                        return;
                    }
                    finishTurn(d);
                    return;
                }
            }
        }
    }

    private static void finishTurn(Draft d) {
        if (wins(d.current())) {
            d.winner = d.currentPlayer;
            return;
        }
        d.turns++;
        if (!d.extraTurn) {
            d.currentPlayer = 1 - d.currentPlayer;
        }
        d.extraTurn = false;
        d.phase = Phase.MAIN;
        d.privilegesUsed = false;
        d.replenished = false;
        d.usedCounterfeiters.clear();
    }
}
