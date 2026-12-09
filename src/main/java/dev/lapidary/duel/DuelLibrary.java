package dev.lapidary.duel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import static dev.lapidary.duel.Ability.EXTRA_TURN;
import static dev.lapidary.duel.Ability.NONE;
import static dev.lapidary.duel.Ability.PRIVILEGE;
import static dev.lapidary.duel.Ability.STEAL;
import static dev.lapidary.duel.Ability.TAKE_TOKEN;

/**
 * The cards of the duel: 67 jewel cards (30, 24 and 13 per level), 4 royals, and the
 * Counterfeiters module's 8 royals and 17 counterfeiters. The designs are original; their numbers
 * and kinds follow the rules.
 */
public final class DuelLibrary {

    public static final int LEVEL_ONE_SIZE = 30;
    public static final int LEVEL_TWO_SIZE = 24;
    public static final int LEVEL_THREE_SIZE = 13;
    public static final int BASE_ROYALS = 4;

    /** A card pattern rotated over the five colours: abilities per colour, cost offsets and pearls. */
    private record Pattern(String noun, int bonus, int points, int crowns, Ability[] abilities, int pearls, int... offsetCounts) {
    }

    private static Ability[] all(Ability a) {
        return new Ability[] {a, a, a, a, a};
    }

    private static final List<Pattern> LEVEL_ONE = List.of(
            new Pattern("Ring", 1, 0, 0, all(NONE), 0, 1, 2, 2, 1),
            new Pattern("Bead", 1, 0, 0, all(TAKE_TOKEN), 0, 2, 1, 3, 1, 4, 1),
            new Pattern("Pendant", 1, 1, 0, all(NONE), 0, 3, 3),
            new Pattern("Cameo", 1, 0, 1, all(NONE), 1, 1, 1, 4, 2),
            new Pattern("Clasp", 1, 0, 0, new Ability[] {PRIVILEGE, EXTRA_TURN, STEAL, PRIVILEGE, EXTRA_TURN}, 0, 1, 2, 3, 2),
            new Pattern("Locket", 1, 0, 0, new Ability[] {STEAL, TAKE_TOKEN, EXTRA_TURN, TAKE_TOKEN, PRIVILEGE}, 1, 2, 2, 4, 1));

    private static final List<Pattern> LEVEL_TWO = List.of(
            new Pattern("Brooch", 1, 1, 1, all(NONE), 1, 1, 2, 2, 2, 3, 2),
            new Pattern("Bracelet", 1, 2, 0, new Ability[] {TAKE_TOKEN, STEAL, PRIVILEGE, STEAL, TAKE_TOKEN}, 1, 2, 4, 4, 2),
            new Pattern("Twin Earrings", 2, 1, 0, all(NONE), 0, 1, 3, 3, 3),
            new Pattern("Diadem", 1, 2, 1, all(EXTRA_TURN), 1, 4, 5));

    private static final List<Pattern> LEVEL_THREE = List.of(
            new Pattern("Tiara", 1, 3, 2, all(NONE), 1, 1, 3, 2, 4, 3, 3),
            new Pattern("Sceptre", 1, 4, 0, all(NONE), 1, 3, 6, 4, 2));

    private static final List<DuelCard> CARDS = buildCards();
    private static final Map<Integer, DuelCard> CARDS_BY_ID =
            CARDS.stream().collect(Collectors.toUnmodifiableMap(DuelCard::id, Function.identity()));
    private static final List<Royal> ROYALS = List.of(
            new Royal(1, 3, Royal.Power.NONE, "Queen Ysolde"),
            new Royal(2, 2, Royal.Power.PRIVILEGE, "King Aurel"),
            new Royal(3, 2, Royal.Power.EXTRA_TURN, "Prince Tamsin"),
            new Royal(4, 2, Royal.Power.STEAL, "Duchess Morwen"),
            new Royal(5, 2, Royal.Power.RESERVE_ANY, "Rani Devika"),
            new Royal(6, 1, Royal.Power.TAKE_GOLD, "Lady Saffron"),
            new Royal(7, 1, Royal.Power.NINE_POINTS_COLOR, "Empress Kiyo"),
            new Royal(8, 1, Royal.Power.NINE_CROWNS, "Sultan Idris"),
            new Royal(9, 1, Royal.Power.TAKE_COUNTERFEITER, "Abbess Veil"),
            new Royal(10, 1, Royal.Power.TAKE_FOUR, "Emir Okonkwo"),
            new Royal(11, 1, Royal.Power.TAKE_TWO_RANDOM, "Chancellor Wen"),
            new Royal(12, 0, Royal.Power.TAKE_THREE, "Grand Vizier Ahmet"));
    private static final List<Counterfeiter> COUNTERFEITERS = buildCounterfeiters();

    private DuelLibrary() {
    }

    public static List<DuelCard> cards() {
        return CARDS;
    }

    public static List<DuelCard> level(int level) {
        return CARDS.stream().filter(c -> c.level() == level).toList();
    }

    public static Optional<DuelCard> card(int id) {
        return Optional.ofNullable(CARDS_BY_ID.get(id));
    }

    /** The four royals of the base game. */
    public static List<Royal> baseRoyals() {
        return ROYALS.subList(0, BASE_ROYALS);
    }

    /** All twelve royals, base and Counterfeiters. */
    public static List<Royal> allRoyals() {
        return ROYALS;
    }

    public static Optional<Royal> royal(int id) {
        return ROYALS.stream().filter(r -> r.id() == id).findFirst();
    }

    public static List<Counterfeiter> counterfeiters() {
        return COUNTERFEITERS;
    }

    public static Optional<Counterfeiter> counterfeiter(int id) {
        return COUNTERFEITERS.stream().filter(c -> c.id() == id).findFirst();
    }

    private static List<DuelCard> buildCards() {
        List<DuelCard> cards = new ArrayList<>();
        int[] id = {1};
        addPatterns(cards, id, 1, LEVEL_ONE);
        addPatterns(cards, id, 2, LEVEL_TWO);
        cards.add(new DuelCard(id[0]++, 2, null, 1, 1, 0, Ability.JOKER, Tokens.of(2, 2, 2, 0, 0, 1), "Prism Brooch"));
        cards.add(new DuelCard(id[0]++, 2, null, 1, 1, 0, Ability.JOKER, Tokens.of(0, 0, 2, 2, 2, 1), "Opal Charm"));
        cards.add(new DuelCard(id[0]++, 2, null, 1, 2, 1, Ability.JOKER, Tokens.of(0, 3, 0, 3, 0, 1), "Harlequin Ring"));
        cards.add(new DuelCard(id[0]++, 2, null, 1, 2, 1, Ability.JOKER, Tokens.of(3, 0, 0, 0, 3, 1), "Mirror Pendant"));
        addPatterns(cards, id, 3, LEVEL_THREE);
        cards.add(new DuelCard(id[0]++, 3, null, 0, 5, 0, NONE, Tokens.of(2, 2, 2, 2, 2, 1), "Crown Jewel"));
        cards.add(new DuelCard(id[0]++, 3, null, 0, 3, 3, NONE, Tokens.of(0, 3, 0, 3, 3, 1), "Royal Seal"));
        cards.add(new DuelCard(id[0]++, 3, null, 1, 3, 2, Ability.JOKER, Tokens.of(3, 0, 3, 3, 0, 1), "Prism Sceptre"));
        return Collections.unmodifiableList(cards);
    }

    private static void addPatterns(List<DuelCard> cards, int[] id, int level, List<Pattern> patterns) {
        for (Pattern p : patterns) {
            for (int c = 0; c < Token.COLORS.size(); c++) {
                Token color = Token.COLORS.get(c);
                Tokens cost = Tokens.of(Token.PEARL, p.pearls());
                for (int i = 0; i < p.offsetCounts().length; i += 2) {
                    Token t = Token.COLORS.get((c + p.offsetCounts()[i]) % Token.COLORS.size());
                    cost = cost.plus(t, p.offsetCounts()[i + 1]);
                }
                cards.add(new DuelCard(id[0]++, level, color, p.bonus(), p.points(), p.crowns(),
                        p.abilities()[c], cost, color.displayName() + " " + p.noun()));
            }
        }
    }

    private static List<Counterfeiter> buildCounterfeiters() {
        List<Counterfeiter> list = new ArrayList<>();
        int id = 1;
        for (int c = 0; c < Token.COLORS.size(); c++) {
            Token color = Token.COLORS.get(c);
            Tokens cost = Tokens.of(Token.GLASS, 1)
                    .plus(Token.COLORS.get((c + 1) % 5), 2)
                    .plus(Token.COLORS.get((c + 3) % 5), 1);
            list.add(new Counterfeiter(id++, Counterfeiter.Power.DISCOUNT_COLOR, color, cost, color.displayName() + " Paste"));
        }
        list.add(cf(id++, Counterfeiter.Power.DISCOUNT_ANY, "Glass Cutter", 1, 1, 1, 0, 0, 0, 0, 1));
        list.add(cf(id++, Counterfeiter.Power.DISCOUNT_THREE, "Master Forger", 0, 0, 0, 1, 2, 0, 0, 2));
        list.add(cf(id++, Counterfeiter.Power.DISCOUNT_PEARL, "Pearl Dyer", 0, 2, 0, 0, 0, 0, 0, 1));
        list.add(cf(id++, Counterfeiter.Power.DOUBLE_PRIVILEGE, "Forged Charter", 0, 0, 1, 1, 0, 0, 0, 1));
        list.add(cf(id++, Counterfeiter.Power.EXTRA_TURN, "Hourglass Smith", 1, 0, 0, 0, 1, 0, 0, 2));
        list.add(cf(id++, Counterfeiter.Power.STEAL, "Pickpocket", 0, 1, 0, 2, 0, 0, 0, 1));
        list.add(cf(id++, Counterfeiter.Power.BRIBE, "Court Briber", 0, 0, 1, 0, 2, 0, 0, 1));
        list.add(cf(id++, Counterfeiter.Power.GLASS_FREE, "Glass Hoarder", 1, 0, 0, 0, 0, 0, 0, 2));
        list.add(cf(id++, Counterfeiter.Power.CROWNS, "False Crown", 0, 1, 0, 1, 0, 1, 0, 2));
        list.add(cf(id++, Counterfeiter.Power.LARGE_RESERVE, "Fence", 0, 0, 2, 0, 1, 0, 0, 1));
        list.add(cf(id++, Counterfeiter.Power.DIG, "Archivist", 0, 0, 1, 1, 0, 0, 0, 2));
        list.add(cf(id++, Counterfeiter.Power.MATCH_BONUS, "Gem Swapper", 2, 0, 0, 1, 0, 0, 0, 1));
        return Collections.unmodifiableList(list);
    }

    private static Counterfeiter cf(int id, Counterfeiter.Power power, String name, int... counts) {
        return new Counterfeiter(id, power, null, Tokens.of(counts), name);
    }
}
