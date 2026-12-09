package dev.lapidary.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The fixed component set: the 90 development cards (40 tier-I, 30 tier-II and 20 tier-III) and
 * the 10 nobles of the published game, card for card. Every colour has the same total cost across
 * a tier (33, 41 and 43 gems), which {@code CardLibraryTest} checks. The card names are ours.
 */
public final class CardLibrary {

    public static final int TIER_ONE_SIZE = 40;
    public static final int TIER_TWO_SIZE = 30;
    public static final int TIER_THREE_SIZE = 20;
    public static final int PATRON_COUNT = 10;
    public static final int PATRON_POINTS = 3;
    public static final int ORIENT_PER_TIER = 10;
    /** Patron added by the Silk Road box (Cities, Trading Posts). */
    public static final int SILK_ROAD_PATRON = 11;
    /** Patron added by the Sun Never Sets box (Orient, Strongholds). */
    public static final int SUN_NEVER_SETS_PATRON = 12;

    /** Level I: 40 cards, 8 per colour. Each line: bonus colour, points, then the cost. */
    private static final List<String> TIER_ONE = List.of(
            "w 0 b3",
            "w 0 r2 k1",
            "w 0 b1 g1 r1 k1",
            "w 0 b2 k2",
            "w 1 g4",
            "w 0 b1 g2 r1 k1",
            "w 0 b2 g2 k1",
            "w 0 w3 b1 k1",
            "b 0 w1 k2",
            "b 0 k3",
            "b 0 w1 g1 r1 k1",
            "b 0 g2 k2",
            "b 1 r4",
            "b 0 w1 g1 r2 k1",
            "b 0 w1 g2 r2",
            "b 0 b1 g3 r1",
            "g 0 w2 b1",
            "g 0 r3",
            "g 0 w1 b1 r1 k1",
            "g 0 b2 r2",
            "g 1 k4",
            "g 0 w1 b1 r1 k2",
            "g 0 b1 r2 k2",
            "g 0 w1 b3 g1",
            "r 0 b2 g1",
            "r 0 w3",
            "r 0 w1 b1 g1 k1",
            "r 0 w2 r2",
            "r 1 w4",
            "r 0 w2 b1 g1 k1",
            "r 0 w2 g1 k2",
            "r 0 w1 r1 k3",
            "k 0 g2 r1",
            "k 0 g3",
            "k 0 w1 b1 g1 r1",
            "k 0 w2 g2",
            "k 1 b4",
            "k 0 w1 b2 g1 r1",
            "k 0 w2 b2 r1",
            "k 0 g1 r3 k1");

    /** Level II: 30 cards, 6 per colour. */
    private static final List<String> TIER_TWO = List.of(
            "w 2 r5",
            "w 3 w6",
            "w 1 g3 r2 k2",
            "w 2 g1 r4 k2",
            "w 1 w2 b3 r3",
            "w 2 r5 k3",
            "b 1 b2 g2 r3",
            "b 1 b2 g3 k3",
            "b 2 b5",
            "b 2 w2 r1 k4",
            "b 2 w5 b3",
            "b 3 b6",
            "g 2 g5",
            "g 3 g6",
            "g 1 w2 b3 k2",
            "g 1 w3 g2 r3",
            "g 2 w4 b2 k1",
            "g 2 b5 g3",
            "r 2 k5",
            "r 3 r6",
            "r 1 w2 r2 k3",
            "r 2 w1 b4 g2",
            "r 1 b3 r2 k3",
            "r 2 w3 k5",
            "k 2 w5",
            "k 3 k6",
            "k 1 w3 b2 g2",
            "k 2 b1 g4 r2",
            "k 1 w3 g3 k2",
            "k 2 g5 r3");

    /** Level III: 20 cards, 4 per colour. */
    private static final List<String> TIER_THREE = List.of(
            "w 4 k7",
            "w 5 w3 k7",
            "w 4 w3 r3 k6",
            "w 3 b3 g3 r5 k3",
            "b 4 w7",
            "b 5 w7 b3",
            "b 4 w6 b3 k3",
            "b 3 w3 g3 r3 k5",
            "g 4 b7",
            "g 5 b7 g3",
            "g 4 w3 b6 g3",
            "g 3 w5 b3 r3 k3",
            "r 4 g7",
            "r 5 g7 r3",
            "r 4 b3 g6 r3",
            "r 3 w3 b5 g3 k3",
            "k 4 r7",
            "k 5 r7 k3",
            "k 4 g3 r6 k3",
            "k 3 w3 b3 g5 r3");
    /**
     * The ten nobles: five ask for 4+4 cards of two neighbouring colours, five for 3+3+3 cards of
     * three colours. Each line is the card bonuses required.
     */
    private static final List<String> NOBLES = List.of(
            "w3 b3 k3",
            "b3 g3 r3",
            "w3 r3 k3",
            "g4 r4",
            "b4 g4",
            "r4 k4",
            "w4 k4",
            "w3 b3 g3",
            "g3 r3 k3",
            "w4 b4");

    private static final List<List<String>> PLACE_NAMES = List.of(
            List.of("Mine", "Quarry", "Riverbed", "Grotto", "Prospect", "Seam", "Lode", "Dig"),
            List.of("Cutter", "Polisher", "Atelier", "Caravan", "Setter", "Workshop"),
            List.of("Palace", "Treasury", "Cathedral", "Crown Vault"));

    private static final List<String> PATRON_NAMES = List.of(
            "Duchess Ilvara", "Margrave Osric", "Abbess Celune", "Admiral Varro", "Countess Mirel",
            "Prince Aldric", "Lady Seraphine", "Archbishop Tolen", "Baroness Quill", "Doge Marenzo");

    private static final List<String> GOLD_NAMES = List.of(
            "Gilded Ledger", "Coin Purse", "Moneychanger", "Bullion Chest", "Tax Farm");
    private static final List<String> JOKER_NAMES = List.of(
            "Mimic Lens", "Chameleon Brooch", "Mirror Cutter", "Twin Facet", "Echo Stone");
    private static final List<String> JOKER_TAKE_NAMES = List.of(
            "Caravanserai", "Silk Broker", "Spice Bazaar", "Harbour Agent", "Camel Train");

    private static final List<Card> CARDS = buildCards();
    private static final List<Card> ORIENT = buildOrient();
    private static final List<Patron> PATRONS = buildPatrons();
    private static final List<City> CITIES = buildCities();
    private static final Map<Integer, Card> CARDS_BY_ID = Stream.concat(CARDS.stream(), ORIENT.stream())
            .collect(Collectors.toUnmodifiableMap(Card::id, Function.identity()));
    private static final Map<Integer, Patron> PATRONS_BY_ID =
            PATRONS.stream().collect(Collectors.toUnmodifiableMap(Patron::id, Function.identity()));

    private CardLibrary() {
    }

    public static List<Card> allCards() {
        return CARDS;
    }

    public static List<Card> tier(int tier) {
        return CARDS.stream().filter(c -> c.tier() == tier).toList();
    }

    /** The ten base patrons. */
    public static List<Patron> allPatrons() {
        return PATRONS.subList(0, PATRON_COUNT);
    }

    /** The base patrons plus those of the expansion boxes in use. */
    public static List<Patron> patrons(Set<Expansion> expansions) {
        List<Patron> pool = new ArrayList<>(allPatrons());
        if (expansions.stream().anyMatch(e -> e.box() == Expansion.Box.SILK_ROAD)) {
            pool.add(PATRONS_BY_ID.get(SILK_ROAD_PATRON));
        }
        if (expansions.stream().anyMatch(e -> e.box() == Expansion.Box.SUN_NEVER_SETS)) {
            pool.add(PATRONS_BY_ID.get(SUN_NEVER_SETS_PATRON));
        }
        return List.copyOf(pool);
    }

    /** The thirty Orient cards. */
    public static List<Card> orientCards() {
        return ORIENT;
    }

    public static List<Card> orientTier(int tier) {
        return ORIENT.stream().filter(c -> c.tier() == tier).toList();
    }

    /** Both faces of the seven city tiles; faces {@code 2k-1} and {@code 2k} share tile {@code k}. */
    public static List<City> allCities() {
        return CITIES;
    }

    public static Optional<City> city(int id) {
        return CITIES.stream().filter(c -> c.id() == id).findFirst();
    }

    public static Optional<Card> card(int id) {
        return Optional.ofNullable(CARDS_BY_ID.get(id));
    }

    public static Optional<Patron> patron(int id) {
        return Optional.ofNullable(PATRONS_BY_ID.get(id));
    }

    private static List<Card> buildCards() {
        List<Card> cards = new ArrayList<>();
        List<List<String>> tiers = List.of(TIER_ONE, TIER_TWO, TIER_THREE);
        int id = 1;
        for (int t = 0; t < tiers.size(); t++) {
            Map<Gem, Integer> perColour = new EnumMap<>(Gem.class);
            for (String line : tiers.get(t)) {
                String[] parts = line.split(" ", 3);
                Gem bonus = Gem.fromCode(parts[0].charAt(0));
                int points = Integer.parseInt(parts[1]);
                int index = perColour.merge(bonus, 1, Integer::sum) - 1;
                String name = bonus.displayName() + " " + PLACE_NAMES.get(t).get(index);
                cards.add(new Card(id++, t + 1, bonus, points, parse(parts[2]), name));
            }
        }
        return Collections.unmodifiableList(cards);
    }

    /** Reads a list such as {@code "w3 b1 k1"}: a gem code followed by its count, space separated. */
    private static TokenSet parse(String counts) {
        TokenSet set = TokenSet.EMPTY;
        for (String part : counts.split(" ")) {
            set = set.plus(Gem.fromCode(part.charAt(0)), Integer.parseInt(part.substring(1)));
        }
        return set;
    }

    private static List<Patron> buildPatrons() {
        List<Patron> patrons = new ArrayList<>();
        for (int i = 0; i < NOBLES.size(); i++) {
            patrons.add(new Patron(i + 1, PATRON_POINTS, parse(NOBLES.get(i)), PATRON_NAMES.get(i)));
        }
        // The extra noble of each expansion box asks for two colours that are not neighbours, so
        // it never repeats one of the ten above.
        patrons.add(new Patron(SILK_ROAD_PATRON, PATRON_POINTS, parse("w4 g4"), "Envoy Bakhtiar"));
        patrons.add(new Patron(SUN_NEVER_SETS_PATRON, PATRON_POINTS, parse("b4 r4"), "Viceroy Amaral"));
        return Collections.unmodifiableList(patrons);
    }

    /**
     * Ten Orient cards per tier: tier I has five gold cards and five colour-copying cards, tier II
     * five copy-and-take cards and five double bonuses, tier III five take cards and five
     * sacrifice cards. Costs are rotated over the colours: this module's card list is our own design.
     */
    private static List<Card> buildOrient() {
        List<Card> cards = new ArrayList<>();
        int id = 101;
        for (int c = 0; c < Gem.COLORS.size(); c++) {
            cards.add(new Card(id++, 1, null, 0, rotate(c, 1, 2, 3, 2), GOLD_NAMES.get(c), CardKind.DOUBLE_GOLD, null));
        }
        for (int c = 0; c < Gem.COLORS.size(); c++) {
            cards.add(new Card(id++, 1, null, 0, rotate(c, 1, 1, 2, 2, 4, 1), JOKER_NAMES.get(c), CardKind.JOKER, null));
        }
        for (int c = 0; c < Gem.COLORS.size(); c++) {
            cards.add(new Card(id++, 2, null, 0, rotate(c, 0, 3, 2, 2, 3, 2), JOKER_TAKE_NAMES.get(c),
                    CardKind.JOKER_TAKE, null));
        }
        for (int c = 0; c < Gem.COLORS.size(); c++) {
            Gem gem = Gem.COLORS.get(c);
            cards.add(new Card(id++, 2, gem, 1, rotate(c, 1, 3, 3, 2, 4, 2), gem.displayName() + " Twin Seam",
                    CardKind.DOUBLE_BONUS, null));
        }
        for (int c = 0; c < Gem.COLORS.size(); c++) {
            Gem gem = Gem.COLORS.get(c);
            cards.add(new Card(id++, 3, gem, 3, rotate(c, 1, 4, 2, 3, 3, 3), gem.displayName() + " Pagoda",
                    CardKind.TAKE, null));
        }
        for (int c = 0; c < Gem.COLORS.size(); c++) {
            Gem gem = Gem.COLORS.get(c);
            Gem price = Gem.COLORS.get((c + 2) % Gem.COLORS.size());
            cards.add(new Card(id++, 3, gem, 4, TokenSet.EMPTY, gem.displayName() + " Shrine",
                    CardKind.SACRIFICE, price));
        }
        return Collections.unmodifiableList(cards);
    }

    /** Seven tiles, two faces each. */
    private static List<City> buildCities() {
        return List.of(
                new City(1, "Amboise", 13, TokenSet.of(4, 0, 0, 0, 0), 4),
                new City(2, "Amboise", 15, TokenSet.of(0, 3, 0, 3, 0), 0),
                new City(3, "Delhi", 12, TokenSet.of(0, 4, 4, 0, 0), 0),
                new City(4, "Delhi", 14, TokenSet.EMPTY, 6),
                new City(5, "Krakow", 13, TokenSet.of(0, 0, 0, 4, 0), 4),
                new City(6, "Krakow", 16, TokenSet.of(2, 0, 2, 0, 2), 0),
                new City(7, "Madrid", 11, TokenSet.of(3, 0, 0, 3, 3), 0),
                new City(8, "Madrid", 15, TokenSet.EMPTY, 5),
                new City(9, "Samarkand", 13, TokenSet.of(0, 0, 4, 0, 0), 4),
                new City(10, "Samarkand", 14, TokenSet.of(0, 0, 3, 0, 3), 0),
                new City(11, "Seoul", 13, TokenSet.of(0, 0, 0, 0, 4), 4),
                new City(12, "Seoul", 12, TokenSet.of(0, 2, 3, 3, 0), 0),
                new City(13, "Timbuktu", 13, TokenSet.of(0, 4, 0, 0, 0), 4),
                new City(14, "Timbuktu", 17, TokenSet.of(1, 1, 1, 1, 1), 0));
    }

    private static TokenSet rotate(int base, int... offsetCounts) {
        TokenSet set = TokenSet.EMPTY;
        for (int i = 0; i < offsetCounts.length; i += 2) {
            Gem gem = Gem.COLORS.get((base + offsetCounts[i]) % Gem.COLORS.size());
            set = set.plus(gem, offsetCounts[i + 1]);
        }
        return set;
    }
}
