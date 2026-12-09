package dev.lapidary.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * Immutable snapshot of a whole game. New states are produced by {@link Rules#apply}.
 *
 * <p>A game is fully determined by its player names, its seed, its expansion modules and the
 * sequence of turns played, which is what lets networked peers stay in sync by exchanging only
 * turns.
 */
public final class GameState {

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 4;
    public static final int TIERS = 3;
    public static final int DISPLAY_SLOTS = 4;
    public static final int ORIENT_SLOTS = 2;
    public static final int CITIES_IN_PLAY = 3;
    public static final int GOLD_TOKENS = 5;

    private final long seed;
    private final Set<Expansion> expansions;
    private final List<PlayerState> players;
    private final List<List<Card>> decks;
    private final List<List<Card>> display;
    private final List<List<Card>> orientDecks;
    private final List<List<Card>> orientDisplay;
    private final List<Patron> patrons;
    private final List<City> cities;
    private final Map<Integer, Garrison> garrisons;
    private final TokenSet bank;
    private final int currentPlayer;
    private final int turnsPlayed;
    private final boolean finalRound;
    private final boolean gameOver;

    GameState(Draft d) {
        this.seed = d.seed;
        EnumSet<Expansion> modules = EnumSet.noneOf(Expansion.class);
        modules.addAll(d.expansions);
        this.expansions = Collections.unmodifiableSet(modules);
        this.players = List.copyOf(d.players);
        this.decks = d.decks.stream().map(List::copyOf).toList();
        // Display slots may be empty (null) once a deck runs out.
        this.display = d.display.stream()
                .map(row -> Collections.unmodifiableList(new ArrayList<>(row)))
                .toList();
        this.orientDecks = d.orientDecks.stream().map(List::copyOf).toList();
        this.orientDisplay = d.orientDisplay.stream()
                .map(row -> Collections.unmodifiableList(new ArrayList<>(row)))
                .toList();
        this.patrons = List.copyOf(d.patrons);
        this.cities = List.copyOf(d.cities);
        this.garrisons = Map.copyOf(d.garrisons);
        this.bank = d.bank;
        this.currentPlayer = d.currentPlayer;
        this.turnsPlayed = d.turnsPlayed;
        this.finalRound = d.finalRound;
        this.gameOver = d.gameOver;
    }

    /** Deals a classic game without expansions. */
    public static GameState newGame(List<String> playerNames, long seed) {
        return newGame(playerNames, seed, Set.of());
    }

    /**
     * Deals a new game: shuffles each tier and the patrons with {@code seed}, then sets up the
     * expansion modules in use.
     */
    public static GameState newGame(List<String> playerNames, long seed, Set<Expansion> expansions) {
        int n = playerNames.size();
        if (n < MIN_PLAYERS || n > MAX_PLAYERS) {
            throw new IllegalArgumentException("A game needs 2 to 4 players, not " + n);
        }
        Random random = new Random(seed);
        Draft d = new Draft();
        d.seed = seed;
        d.expansions.addAll(expansions);
        for (String name : playerNames) {
            d.players.add(PlayerState.fresh(Objects.requireNonNull(name)));
        }
        for (int tier = 1; tier <= TIERS; tier++) {
            List<Card> deck = new ArrayList<>(CardLibrary.tier(tier));
            Collections.shuffle(deck, random);
            List<Card> row = new ArrayList<>();
            for (int i = 0; i < DISPLAY_SLOTS; i++) {
                row.add(deck.removeFirst());
            }
            d.decks.add(deck);
            d.display.add(row);
        }
        if (!expansions.contains(Expansion.CITIES)) {
            List<Patron> patrons = new ArrayList<>(CardLibrary.patrons(expansions));
            Collections.shuffle(patrons, random);
            d.patrons.addAll(patrons.subList(0, n + 1));
        }
        if (expansions.contains(Expansion.ORIENT)) {
            for (int tier = 1; tier <= TIERS; tier++) {
                List<Card> deck = new ArrayList<>(CardLibrary.orientTier(tier));
                Collections.shuffle(deck, random);
                List<Card> row = new ArrayList<>();
                for (int i = 0; i < ORIENT_SLOTS; i++) {
                    row.add(deck.removeFirst());
                }
                d.orientDecks.add(deck);
                d.orientDisplay.add(row);
            }
        }
        if (expansions.contains(Expansion.CITIES)) {
            List<Integer> tiles = new ArrayList<>();
            for (int tile = 1; tile <= CardLibrary.allCities().size() / 2; tile++) {
                tiles.add(tile);
            }
            Collections.shuffle(tiles, random);
            for (int tile : tiles.subList(0, CITIES_IN_PLAY)) {
                int face = 2 * tile - (random.nextBoolean() ? 1 : 0);
                d.cities.add(CardLibrary.city(face).orElseThrow());
            }
        }
        int perColor = gemsPerColor(n);
        TokenSet bank = TokenSet.of(Gem.GOLD, GOLD_TOKENS);
        for (Gem gem : Gem.COLORS) {
            bank = bank.with(gem, perColor);
        }
        d.bank = bank;
        return new GameState(d);
    }

    /** Coloured tokens of each kind in the bank at the start: 4, 5 or 7 for 2, 3 or 4 players. */
    public static int gemsPerColor(int playerCount) {
        return switch (playerCount) {
            case 2 -> 4;
            case 3 -> 5;
            case 4 -> 7;
            default -> throw new IllegalArgumentException("Unsupported player count " + playerCount);
        };
    }

    public long seed() {
        return seed;
    }

    public Set<Expansion> expansions() {
        return expansions;
    }

    public boolean uses(Expansion expansion) {
        return expansions.contains(expansion);
    }

    public List<PlayerState> players() {
        return players;
    }

    public PlayerState player(int seat) {
        return players.get(seat);
    }

    public int playerCount() {
        return players.size();
    }

    public int currentPlayer() {
        return currentPlayer;
    }

    public PlayerState current() {
        return players.get(currentPlayer);
    }

    public int turnsPlayed() {
        return turnsPlayed;
    }

    /** 1-based round number, counting from the first player's turn. */
    public int round() {
        return turnsPlayed / players.size() + 1;
    }

    public TokenSet bank() {
        return bank;
    }

    public List<Patron> patrons() {
        return patrons;
    }

    /** City tiles in play (Cities module); empty otherwise. */
    public List<City> cities() {
        return cities;
    }

    /** Face-down cards left in a tier's deck; index 0 is the top. */
    public List<Card> deck(int tier) {
        return decks.get(tier - 1);
    }

    /** The four display slots of a tier; an entry is {@code null} once its slot cannot be refilled. */
    public List<Card> display(int tier) {
        return display.get(tier - 1);
    }

    /** The Orient deck of a tier; empty without the Orient module. */
    public List<Card> orientDeck(int tier) {
        return orientDecks.isEmpty() ? List.of() : orientDecks.get(tier - 1);
    }

    /** The two Orient display slots of a tier; empty without the Orient module. */
    public List<Card> orientDisplay(int tier) {
        return orientDisplay.isEmpty() ? List.of() : orientDisplay.get(tier - 1);
    }

    /** Every face-up card of a tier, base and Orient. */
    public List<Card> faceUp(int tier) {
        List<Card> cards = new ArrayList<>();
        for (Card card : display(tier)) {
            if (card != null) {
                cards.add(card);
            }
        }
        for (Card card : orientDisplay(tier)) {
            if (card != null) {
                cards.add(card);
            }
        }
        return cards;
    }

    /** Strongholds standing on face-up cards, by card id (Strongholds module). */
    public Map<Integer, Garrison> garrisons() {
        return garrisons;
    }

    public Optional<Garrison> garrison(int cardId) {
        return Optional.ofNullable(garrisons.get(cardId));
    }

    /** Strongholds a player has not placed yet. */
    public int strongholdsInSupply(int seat) {
        int placed = garrisons.values().stream().filter(g -> g.seat() == seat).mapToInt(Garrison::count).sum();
        return Rules.STRONGHOLDS - placed;
    }

    public boolean isFinalRound() {
        return finalRound;
    }

    public boolean isGameOver() {
        return gameOver;
    }

    /** A face-up card, base or Orient. */
    public Optional<Card> displayedCard(int cardId) {
        for (int tier = 1; tier <= TIERS; tier++) {
            for (Card card : faceUp(tier)) {
                if (card.id() == cardId) {
                    return Optional.of(card);
                }
            }
        }
        return Optional.empty();
    }

    /** Whether a player fulfils any city in play (Cities module). */
    public boolean fulfilsCity(int seat) {
        PlayerState p = players.get(seat);
        int prestige = p.points();
        TokenSet bonuses = p.bonuses();
        return cities.stream().anyMatch(c -> c.isFulfilledBy(prestige, bonuses));
    }

    /**
     * Seats of the winners: most points, ties broken by fewest purchased cards. With the Cities
     * module only players who fulfil a city compete. Several seats are returned only when they
     * are still tied. Empty while the game is running.
     */
    public List<Integer> winners() {
        if (!gameOver) {
            return List.of();
        }
        List<Integer> contenders = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) {
            if (!uses(Expansion.CITIES) || fulfilsCity(i)) {
                contenders.add(i);
            }
        }
        int bestPoints = contenders.stream().mapToInt(i -> players.get(i).points()).max().orElse(0);
        int fewestCards = contenders.stream()
                .filter(i -> players.get(i).points() == bestPoints)
                .mapToInt(i -> players.get(i).purchased().size())
                .min().orElse(0);
        return contenders.stream()
                .filter(i -> players.get(i).points() == bestPoints
                        && players.get(i).purchased().size() == fewestCards)
                .toList();
    }

    Draft draft() {
        Draft d = new Draft();
        d.seed = seed;
        d.expansions.addAll(expansions);
        d.players.addAll(players);
        decks.forEach(deck -> d.decks.add(new ArrayList<>(deck)));
        display.forEach(row -> d.display.add(new ArrayList<>(row)));
        orientDecks.forEach(deck -> d.orientDecks.add(new ArrayList<>(deck)));
        orientDisplay.forEach(row -> d.orientDisplay.add(new ArrayList<>(row)));
        d.patrons.addAll(patrons);
        d.cities.addAll(cities);
        d.garrisons.putAll(garrisons);
        d.bank = bank;
        d.currentPlayer = currentPlayer;
        d.turnsPlayed = turnsPlayed;
        d.finalRound = finalRound;
        d.gameOver = gameOver;
        return d;
    }

    /** Mutable working copy used while a turn is being resolved. */
    static final class Draft {
        long seed;
        final Set<Expansion> expansions = EnumSet.noneOf(Expansion.class);
        final List<PlayerState> players = new ArrayList<>();
        final List<List<Card>> decks = new ArrayList<>();
        final List<List<Card>> display = new ArrayList<>();
        final List<List<Card>> orientDecks = new ArrayList<>();
        final List<List<Card>> orientDisplay = new ArrayList<>();
        final List<Patron> patrons = new ArrayList<>();
        final List<City> cities = new ArrayList<>();
        final Map<Integer, Garrison> garrisons = new HashMap<>();
        TokenSet bank = TokenSet.EMPTY;
        int currentPlayer;
        int turnsPlayed;
        boolean finalRound;
        boolean gameOver;

        PlayerState current() {
            return players.get(currentPlayer);
        }

        void setCurrent(PlayerState state) {
            players.set(currentPlayer, state);
        }

        boolean uses(Expansion expansion) {
            return expansions.contains(expansion);
        }

        GameState freeze() {
            return new GameState(this);
        }
    }
}
