package dev.lapidary.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameSetupTest {

    @ParameterizedTest
    @CsvSource({"2, 4", "3, 5", "4, 7"})
    void bankDependsOnPlayerCount(int players, int perColour) {
        GameState state = TestStates.newGame(players);
        for (Gem gem : Gem.COLORS) {
            assertEquals(perColour, state.bank().get(gem));
        }
        assertEquals(5, state.bank().get(Gem.GOLD));
        assertEquals(players + 1, state.patrons().size());
        assertEquals(players, state.playerCount());
    }

    @Test
    void fourCardsOfEachTierAreDealt() {
        GameState state = TestStates.newGame(2);
        Set<Integer> seen = new HashSet<>();
        for (int tier = 1; tier <= 3; tier++) {
            assertEquals(4, state.display(tier).size());
            for (Card c : state.display(tier)) {
                assertEquals(tier, c.tier());
                assertTrue(seen.add(c.id()));
            }
            for (Card c : state.deck(tier)) {
                assertEquals(tier, c.tier());
                assertTrue(seen.add(c.id()));
            }
        }
        assertEquals(36, state.deck(1).size());
        assertEquals(26, state.deck(2).size());
        assertEquals(16, state.deck(3).size());
        assertEquals(90, seen.size());
    }

    @Test
    void playersStartEmpty() {
        GameState state = TestStates.newGame(3);
        for (PlayerState p : state.players()) {
            assertEquals(TokenSet.EMPTY, p.tokens());
            assertEquals(0, p.points());
            assertTrue(p.purchased().isEmpty());
            assertTrue(p.reserved().isEmpty());
        }
        assertEquals(0, state.currentPlayer());
        assertEquals(1, state.round());
        assertFalse(state.isGameOver());
    }

    @Test
    void sameSeedSameDeal() {
        GameState a = GameState.newGame(List.of("A", "B"), 7);
        GameState b = GameState.newGame(List.of("A", "B"), 7);
        GameState c = GameState.newGame(List.of("A", "B"), 8);
        for (int tier = 1; tier <= 3; tier++) {
            assertEquals(a.deck(tier), b.deck(tier));
            assertEquals(a.display(tier), b.display(tier));
        }
        assertEquals(a.patrons(), b.patrons());
        assertNotEquals(a.deck(1), c.deck(1));
    }

    @Test
    void playerCountIsTwoToFour() {
        assertThrows(IllegalArgumentException.class, () -> GameState.newGame(List.of("Solo"), 1));
        assertThrows(IllegalArgumentException.class, () -> GameState.newGame(List.of("A", "B", "C", "D", "E"), 1));
    }

    @Test
    void stateListsAreUnmodifiable() {
        GameState state = TestStates.newGame(2);
        assertThrows(UnsupportedOperationException.class, () -> state.players().clear());
        assertThrows(UnsupportedOperationException.class, () -> state.display(1).set(0, null));
        assertThrows(UnsupportedOperationException.class, () -> state.deck(1).clear());
        assertThrows(UnsupportedOperationException.class, () -> state.patrons().clear());
    }
}
