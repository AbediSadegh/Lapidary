package dev.lapidary.core;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CardLibraryTest {

    @Test
    void tiersHaveStandardSizes() {
        assertEquals(40, CardLibrary.tier(1).size());
        assertEquals(30, CardLibrary.tier(2).size());
        assertEquals(20, CardLibrary.tier(3).size());
        assertEquals(90, CardLibrary.allCards().size());
    }

    @Test
    void cardIdsAreUniqueAndResolvable() {
        Set<Integer> ids = new HashSet<>();
        for (Card card : CardLibrary.allCards()) {
            assertTrue(ids.add(card.id()), "duplicate id " + card.id());
            assertEquals(card, CardLibrary.card(card.id()).orElseThrow());
        }
        assertFalse(CardLibrary.card(0).isPresent());
        assertFalse(CardLibrary.card(91).isPresent());
    }

    @Test
    void everyColourIsEquallyRepresented() {
        for (int tier = 1; tier <= 3; tier++) {
            int perColour = CardLibrary.tier(tier).size() / 5;
            for (Gem gem : Gem.COLORS) {
                int t = tier;
                long count = CardLibrary.tier(tier).stream().filter(c -> c.bonus() == gem).count();
                assertEquals(perColour, count, "tier " + t + " " + gem);
            }
        }
    }

    @Test
    void pointsGrowWithTier() {
        for (Card c : CardLibrary.tier(1)) {
            assertTrue(c.points() <= 1);
            assertTrue(c.cost().total() >= 3 && c.cost().total() <= 5, c.name());
        }
        for (Card c : CardLibrary.tier(2)) {
            assertTrue(c.points() >= 1 && c.points() <= 3, c.name());
        }
        for (Card c : CardLibrary.tier(3)) {
            assertTrue(c.points() >= 3 && c.points() <= 5, c.name());
        }
    }

    @Test
    void costsNeverIncludeGold() {
        for (Card c : CardLibrary.allCards()) {
            assertEquals(0, c.cost().get(Gem.GOLD));
            assertTrue(c.cost().total() > 0);
        }
    }

    /** The published game's cost totals per tier: how many cards cost 3, 4, 5... gems. */
    @Test
    void costTotalsMatchThePublishedGame() {
        assertEquals(Map.of(3, 10L, 4, 15L, 5, 15L), costTotals(1));
        assertEquals(Map.of(5, 5L, 6, 5L, 7, 10L, 8, 10L), costTotals(2));
        assertEquals(Map.of(7, 5L, 10, 5L, 12, 5L, 14, 5L), costTotals(3));
    }

    @Test
    void pointsMatchThePublishedGame() {
        assertEquals(Map.of(0, 35L, 1, 5L), pointCounts(1));
        assertEquals(Map.of(1, 10L, 2, 15L, 3, 5L), pointCounts(2));
        assertEquals(Map.of(3, 5L, 4, 10L, 5, 5L), pointCounts(3));
    }

    /** The cards are balanced: each colour is asked for equally often within a tier. */
    @Test
    void everyColourIsDemandedEquallyOften() {
        int[] expected = {33, 41, 43};
        for (int tier = 1; tier <= 3; tier++) {
            for (Gem gem : Gem.COLORS) {
                int demand = CardLibrary.tier(tier).stream().mapToInt(c -> c.cost().get(gem)).sum();
                assertEquals(expected[tier - 1], demand, "tier " + tier + " " + gem);
            }
        }
    }

    @Test
    void spotCheckAgainstThePublishedCards() {
        // First white card: three sapphires. Last black tier-III card: 3 each of white, sapphire,
        // ruby and 5 emerald, worth 3 points.
        Card first = CardLibrary.tier(1).getFirst();
        assertEquals(Gem.WHITE, first.bonus());
        assertEquals(TokenSet.of(0, 3, 0, 0, 0), first.cost());
        Card last = CardLibrary.tier(3).getLast();
        assertEquals(Gem.BLACK, last.bonus());
        assertEquals(3, last.points());
        assertEquals(TokenSet.of(3, 3, 5, 3, 0), last.cost());
        // Level III's four-pointers cost 7 of one colour or a 3-6-3 mix; the five-pointers 7 + 3.
        assertTrue(CardLibrary.tier(3).stream().filter(c -> c.points() == 5)
                .allMatch(c -> c.cost().max() == 7 && c.cost().total() == 10));
    }

    /** Five nobles ask for 4+4 of two neighbouring colours, five for 3+3+3 of three colours. */
    @Test
    void noblesMatchThePublishedGame() {
        List<Patron> nobles = CardLibrary.allPatrons();
        assertEquals(5, nobles.stream().filter(p -> p.requirement().total() == 8).count());
        assertEquals(5, nobles.stream().filter(p -> p.requirement().total() == 9).count());
        assertTrue(nobles.contains(new Patron(8, 3, TokenSet.of(3, 3, 3, 0, 0), "Archbishop Tolen")));
        for (Patron p : nobles) {
            Set<Integer> needed = new HashSet<>();
            for (Gem g : Gem.COLORS) {
                if (p.requirement().get(g) > 0) {
                    needed.add(Gem.COLORS.indexOf(g));
                }
            }
            assertTrue(neighbours(needed), p.name() + " " + needed);
        }
        // the two extra nobles of the expansion boxes never repeat one of the ten
        Set<TokenSet> base = new HashSet<>();
        nobles.forEach(p -> base.add(p.requirement()));
        for (int id : List.of(CardLibrary.SILK_ROAD_PATRON, CardLibrary.SUN_NEVER_SETS_PATRON)) {
            assertFalse(base.contains(CardLibrary.patron(id).orElseThrow().requirement()));
        }
    }

    @Test
    void sevenCitiesWithTwoFacesEach() {
        assertEquals(14, CardLibrary.allCities().size());
        assertEquals(Set.of("Amboise", "Delhi", "Krakow", "Madrid", "Samarkand", "Seoul", "Timbuktu"),
                CardLibrary.allCities().stream().map(City::name).collect(java.util.stream.Collectors.toSet()));
    }

    /** Whether the colours are consecutive on the wheel white-blue-green-red-black-white. */
    private static boolean neighbours(Set<Integer> colours) {
        for (int start = 0; start < 5; start++) {
            Set<Integer> run = new HashSet<>();
            for (int i = 0; i < colours.size(); i++) {
                run.add((start + i) % 5);
            }
            if (run.equals(colours)) {
                return true;
            }
        }
        return false;
    }

    private static Map<Integer, Long> costTotals(int tier) {
        return CardLibrary.tier(tier).stream()
                .collect(Collectors.groupingBy(c -> c.cost().total(), Collectors.counting()));
    }

    private static Map<Integer, Long> pointCounts(int tier) {
        return CardLibrary.tier(tier).stream()
                .collect(Collectors.groupingBy(Card::points, Collectors.counting()));
    }

    @Test
    void tenPatronsWorthThreePointsEach() {
        assertEquals(10, CardLibrary.allPatrons().size());
        Set<TokenSet> requirements = new HashSet<>();
        for (Patron p : CardLibrary.allPatrons()) {
            assertEquals(3, p.points());
            assertTrue(p.requirement().total() == 8 || p.requirement().total() == 9, p.name());
            assertTrue(requirements.add(p.requirement()), "duplicate patron " + p.name());
        }
    }
}
