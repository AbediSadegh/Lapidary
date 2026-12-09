package dev.lapidary.duel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * Immutable snapshot of a duel. New states come from {@link DuelRules#apply}.
 *
 * <p>Random events after the deal (refilling the board, drawing from the bag) use a generator
 * whose state is part of the snapshot, so every peer replaying the same moves sees the same
 * result.
 */
public final class DuelState {

    public static final int SIZE = 5;
    public static final int CELLS = SIZE * SIZE;
    public static final int PRIVILEGES = 3;
    /** Pyramid slots per level: five level-1 cards, four level-2, three level-3. */
    public static final List<Integer> PYRAMID = List.of(5, 4, 3);
    public static final int MARKET_SIZE = 3;
    public static final int ROYALS_SHOWN = 4;
    /** Board cells in the order they are filled: a spiral out from the centre. */
    public static final List<Integer> SPIRAL = spiral();

    /** Where the current turn stands, when no pending effect waits for a decision. */
    public enum Phase {
        /** Optional actions may still be taken, then the mandatory action. */
        MAIN,
        /** The mandatory action is done; end-of-turn powers may be used. */
        END,
        /** Tokens above the limit must be returned. */
        DISCARD
    }

    private final long seed;
    private final boolean counterfeiters;
    private final long rng;
    private final List<DuelPlayer> players;
    private final List<Token> board;
    private final Tokens bag;
    private final List<List<DuelCard>> decks;
    private final List<List<DuelCard>> pyramid;
    private final List<Counterfeiter> market;
    private final List<Counterfeiter> marketDeck;
    private final List<Royal> royals;
    private final List<Royal> royalDeck;
    private final int currentPlayer;
    private final int moves;
    private final int turns;
    private final Phase phase;
    private final boolean privilegesUsed;
    private final boolean replenished;
    private final List<Pending> pending;
    private final Set<Integer> usedCounterfeiters;
    private final boolean extraTurn;
    private final int winner;

    DuelState(Draft d) {
        this.seed = d.seed;
        this.counterfeiters = d.counterfeiters;
        this.rng = d.rng;
        this.players = List.copyOf(d.players);
        this.board = Collections.unmodifiableList(new ArrayList<>(d.board));
        this.bag = d.bag;
        this.decks = d.decks.stream().map(List::copyOf).toList();
        this.pyramid = d.pyramid.stream().map(row -> Collections.unmodifiableList(new ArrayList<>(row))).toList();
        this.market = Collections.unmodifiableList(new ArrayList<>(d.market));
        this.marketDeck = List.copyOf(d.marketDeck);
        this.royals = List.copyOf(d.royals);
        this.royalDeck = List.copyOf(d.royalDeck);
        this.currentPlayer = d.currentPlayer;
        this.moves = d.moves;
        this.turns = d.turns;
        this.phase = d.phase;
        this.privilegesUsed = d.privilegesUsed;
        this.replenished = d.replenished;
        this.pending = List.copyOf(d.pending);
        this.usedCounterfeiters = Set.copyOf(d.usedCounterfeiters);
        this.extraTurn = d.extraTurn;
        this.winner = d.winner;
    }

    /**
     * Deals a duel: shuffles the decks, royals and counterfeiters, fills the board from the bag
     * and picks the first player at random; the other player takes a privilege.
     */
    public static DuelState newGame(List<String> names, long seed, boolean counterfeiters) {
        if (names.size() != 2) {
            throw new IllegalArgumentException("A duel needs exactly 2 players, not " + names.size());
        }
        Random random = new Random(seed);
        Draft d = new Draft();
        d.seed = seed;
        d.counterfeiters = counterfeiters;
        for (String name : names) {
            d.players.add(DuelPlayer.fresh(Objects.requireNonNull(name)));
        }
        for (int level = 1; level <= 3; level++) {
            List<DuelCard> deck = new ArrayList<>(DuelLibrary.level(level));
            Collections.shuffle(deck, random);
            List<DuelCard> row = new ArrayList<>();
            for (int i = 0; i < PYRAMID.get(level - 1); i++) {
                row.add(deck.removeFirst());
            }
            d.decks.add(deck);
            d.pyramid.add(row);
        }
        if (counterfeiters) {
            List<Royal> all = new ArrayList<>(DuelLibrary.allRoyals());
            Collections.shuffle(all, random);
            d.royals.addAll(all.subList(0, ROYALS_SHOWN));
            d.royalDeck.addAll(all.subList(ROYALS_SHOWN, all.size()));
            List<Counterfeiter> cfs = new ArrayList<>(DuelLibrary.counterfeiters());
            Collections.shuffle(cfs, random);
            for (int i = 0; i < MARKET_SIZE; i++) {
                d.market.add(cfs.removeFirst());
            }
            d.marketDeck.addAll(cfs);
        } else {
            d.royals.addAll(DuelLibrary.baseRoyals());
        }
        Tokens bag = Tokens.of(Token.PEARL, 2).plus(Token.GOLD, 3);
        for (Token color : Token.COLORS) {
            bag = bag.plus(color, 4);
        }
        if (counterfeiters) {
            bag = bag.plus(Token.GLASS, 4);
        }
        d.bag = bag;
        for (int i = 0; i < CELLS; i++) {
            d.board.add(null);
        }
        d.rng = random.nextLong();
        d.fillBoard();
        d.currentPlayer = random.nextInt(2);
        d.players.set(1 - d.currentPlayer, d.players.get(1 - d.currentPlayer).withPrivileges(1));
        return new DuelState(d);
    }

    private static List<Integer> spiral() {
        List<Integer> order = new ArrayList<>();
        int r = SIZE / 2;
        int c = SIZE / 2;
        order.add(r * SIZE + c);
        int[][] dirs = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}};
        int dir = 0;
        int step = 1;
        while (order.size() < CELLS) {
            for (int rep = 0; rep < 2 && order.size() < CELLS; rep++) {
                for (int k = 0; k < step && order.size() < CELLS; k++) {
                    r += dirs[dir][0];
                    c += dirs[dir][1];
                    if (r >= 0 && r < SIZE && c >= 0 && c < SIZE) {
                        order.add(r * SIZE + c);
                    }
                }
                dir = (dir + 1) % dirs.length;
            }
            step++;
        }
        return List.copyOf(order);
    }

    public long seed() {
        return seed;
    }

    /** Whether the Counterfeiters module is in play. */
    public boolean counterfeiters() {
        return counterfeiters;
    }

    public List<DuelPlayer> players() {
        return players;
    }

    public DuelPlayer player(int seat) {
        return players.get(seat);
    }

    public int currentPlayer() {
        return currentPlayer;
    }

    public DuelPlayer current() {
        return players.get(currentPlayer);
    }

    public DuelPlayer opponent() {
        return players.get(1 - currentPlayer);
    }

    /** The 25 board cells, row by row; {@code null} for an empty cell. */
    public List<Token> board() {
        return board;
    }

    public Token cell(int index) {
        return board.get(index);
    }

    public Tokens bag() {
        return bag;
    }

    /** Face-down cards of a level, top first. */
    public List<DuelCard> deck(int level) {
        return decks.get(level - 1);
    }

    /** The pyramid row of a level; {@code null} where a slot could not be refilled. */
    public List<DuelCard> pyramid(int level) {
        return pyramid.get(level - 1);
    }

    /** Face-up counterfeiters; {@code null} where the deck ran out. Empty without the module. */
    public List<Counterfeiter> market() {
        return market;
    }

    public List<Counterfeiter> marketDeck() {
        return marketDeck;
    }

    /** Royals still available. */
    public List<Royal> royals() {
        return royals;
    }

    /** Royals that replace those bribed (Counterfeiters). */
    public List<Royal> royalDeck() {
        return royalDeck;
    }

    /** Privileges above the board, not held by either player. */
    public int tablePrivileges() {
        return PRIVILEGES - players.get(0).privileges() - players.get(1).privileges();
    }

    /** Grows with every move; identifies a position. */
    public int moves() {
        return moves;
    }

    /** Completed turns. */
    public int turns() {
        return turns;
    }

    public Phase phase() {
        return phase;
    }

    public boolean privilegesUsed() {
        return privilegesUsed;
    }

    public boolean replenished() {
        return replenished;
    }

    /** Effects waiting for decisions, the first one next. */
    public List<Pending> pending() {
        return pending;
    }

    public Optional<Pending> nextPending() {
        return pending.isEmpty() ? Optional.empty() : Optional.of(pending.getFirst());
    }

    /** Counterfeiters whose power was used this turn. */
    public Set<Integer> usedCounterfeiters() {
        return usedCounterfeiters;
    }

    /** Whether the current player plays again after this turn. */
    public boolean extraTurn() {
        return extraTurn;
    }

    public boolean isGameOver() {
        return winner >= 0;
    }

    /** The winning seat, or -1 while the game runs. */
    public int winner() {
        return winner;
    }

    /** A card in the pyramid. */
    public Optional<DuelCard> pyramidCard(int cardId) {
        for (List<DuelCard> row : pyramid) {
            for (DuelCard c : row) {
                if (c != null && c.id() == cardId) {
                    return Optional.of(c);
                }
            }
        }
        return Optional.empty();
    }

    public Optional<Counterfeiter> marketCard(int id) {
        return market.stream().filter(c -> c != null && c.id() == id).findFirst();
    }

    Draft draft() {
        Draft d = new Draft();
        d.seed = seed;
        d.counterfeiters = counterfeiters;
        d.rng = rng;
        d.players.addAll(players);
        d.board.addAll(board);
        d.bag = bag;
        decks.forEach(deck -> d.decks.add(new ArrayList<>(deck)));
        pyramid.forEach(row -> d.pyramid.add(new ArrayList<>(row)));
        d.market.addAll(market);
        d.marketDeck.addAll(marketDeck);
        d.royals.addAll(royals);
        d.royalDeck.addAll(royalDeck);
        d.currentPlayer = currentPlayer;
        d.moves = moves;
        d.turns = turns;
        d.phase = phase;
        d.privilegesUsed = privilegesUsed;
        d.replenished = replenished;
        d.pending.addAll(pending);
        d.usedCounterfeiters.addAll(usedCounterfeiters);
        d.extraTurn = extraTurn;
        d.winner = winner;
        return d;
    }

    /**
     * A copy whose future random events differ. Computer players simulate refills with it, so
     * they never learn the outcome the real generator will produce.
     */
    public DuelState withRandomness(long newRng) {
        Draft d = draft();
        d.rng = newRng;
        return d.freeze();
    }

    /** Mutable working copy used while a move is resolved. */
    static final class Draft {
        long seed;
        boolean counterfeiters;
        long rng;
        final List<DuelPlayer> players = new ArrayList<>();
        final List<Token> board = new ArrayList<>();
        Tokens bag = Tokens.EMPTY;
        final List<List<DuelCard>> decks = new ArrayList<>();
        final List<List<DuelCard>> pyramid = new ArrayList<>();
        final List<Counterfeiter> market = new ArrayList<>();
        final List<Counterfeiter> marketDeck = new ArrayList<>();
        final List<Royal> royals = new ArrayList<>();
        final List<Royal> royalDeck = new ArrayList<>();
        int currentPlayer;
        int moves;
        int turns;
        Phase phase = Phase.MAIN;
        boolean privilegesUsed;
        boolean replenished;
        final List<Pending> pending = new ArrayList<>();
        final Set<Integer> usedCounterfeiters = new HashSet<>();
        boolean extraTurn;
        int winner = -1;

        DuelPlayer current() {
            return players.get(currentPlayer);
        }

        DuelPlayer opponent() {
            return players.get(1 - currentPlayer);
        }

        void setCurrent(DuelPlayer p) {
            players.set(currentPlayer, p);
        }

        void setOpponent(DuelPlayer p) {
            players.set(1 - currentPlayer, p);
        }

        /** SplitMix64: small, fast and fully determined by its state. */
        long nextLong() {
            rng += 0x9E3779B97F4A7C15L;
            long z = rng;
            z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            return z ^ (z >>> 31);
        }

        int nextInt(int bound) {
            return (int) Math.floorMod(nextLong(), (long) bound);
        }

        /** Draws a random token from the bag, or {@code null} when it is empty. */
        Token drawFromBag() {
            int total = bag.total();
            if (total == 0) {
                return null;
            }
            int pick = nextInt(total);
            for (Token t : Token.values()) {
                if (pick < bag.get(t)) {
                    bag = bag.plus(t, -1);
                    return t;
                }
                pick -= bag.get(t);
            }
            throw new IllegalStateException("bag accounting");
        }

        /** Fills empty cells in spiral order until the bag is empty or the board is full. */
        void fillBoard() {
            for (int cell : SPIRAL) {
                if (board.get(cell) == null) {
                    Token t = drawFromBag();
                    if (t == null) {
                        return;
                    }
                    board.set(cell, t);
                }
            }
        }

        DuelState freeze() {
            return new DuelState(this);
        }
    }
}
