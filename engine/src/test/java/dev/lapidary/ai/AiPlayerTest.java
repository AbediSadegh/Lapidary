package dev.lapidary.ai;

import dev.lapidary.core.Action;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.Action.TakeGems;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Gem;
import dev.lapidary.core.Rules;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.Turn;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiPlayerTest {

    private static final int TURN_LIMIT = 600;

    /** Plays a whole game; every turn the bots choose goes through the rules engine. */
    static GameState playOut(List<AiPlayer> bots, long seed) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < bots.size(); i++) {
            names.add("Bot " + i);
        }
        GameState state = GameState.newGame(names, seed);
        while (!state.isGameOver()) {
            if (state.turnsPlayed() > TURN_LIMIT) {
                throw new AssertionError("Game did not finish in " + TURN_LIMIT + " turns");
            }
            Turn turn = bots.get(state.currentPlayer()).chooseTurn(state);
            state = Rules.apply(state, turn);
        }
        return state;
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void botsFinishGamesForEveryPlayerCount(Difficulty difficulty) {
        for (int players = 2; players <= 4; players++) {
            List<AiPlayer> bots = new ArrayList<>();
            for (int i = 0; i < players; i++) {
                bots.add(new AiPlayer(difficulty, i));
            }
            GameState end = playOut(bots, 100 + players);
            assertTrue(end.isGameOver());
            int best = end.players().stream().mapToInt(p -> p.points()).max().orElseThrow();
            assertTrue(best >= Rules.WINNING_POINTS, "a game ends only when someone reaches 15");
            assertEquals(0, end.turnsPlayed() % players, "everyone plays the same number of turns");
        }
    }

    @Test
    void normalBeatsEasyMostOfTheTime() {
        assertTrue(winsOutOf(Difficulty.NORMAL, Difficulty.EASY, 20) >= 14);
    }

    @Test
    void hardBeatsEasyMostOfTheTime() {
        assertTrue(winsOutOf(Difficulty.HARD, Difficulty.EASY, 12) >= 9);
    }

    @Test
    void hardBeatsNormalMostOfTheTime() {
        assertTrue(winsOutOf(Difficulty.HARD, Difficulty.NORMAL, 16) >= 11);
    }

    @Test
    void mixedTablesNeverStall() {
        for (int g = 0; g < 30; g++) {
            int players = 2 + g % 3;
            List<AiPlayer> bots = new ArrayList<>();
            for (int i = 0; i < players; i++) {
                bots.add(new AiPlayer(Difficulty.values()[(g + i) % 3], g * 7L + i));
            }
            GameState end = playOut(bots, 20_000 + g);
            assertTrue(end.turnsPlayed() / players <= 45, "game " + g + " dragged on");
        }
    }

    /** Games won by {@code strong} against {@code weak}, alternating who starts. */
    private static int winsOutOf(Difficulty strong, Difficulty weak, int games) {
        int wins = 0;
        for (int g = 0; g < games; g++) {
            boolean strongFirst = g % 2 == 0;
            AiPlayer a = new AiPlayer(strongFirst ? strong : weak, g);
            AiPlayer b = new AiPlayer(strongFirst ? weak : strong, g + 1000);
            GameState end = playOut(List.of(a, b), 5000 + g);
            int strongSeat = strongFirst ? 0 : 1;
            if (end.winners().equals(List.of(strongSeat))) {
                wins++;
            }
        }
        return wins;
    }

    @Test
    void discardsReturnExactlyTheExcessAndKeepGold() {
        GameState s = GameState.newGame(List.of("A", "B"), 3);
        // Seat 0 ends up holding 9 tokens including 2 gold; seat 1 makes harmless moves.
        s = play(s, new TakeGems(TokenSet.of(1, 1, 1)));
        s = play(s, new ReserveFromDeck(1));
        s = play(s, new ReserveFromDeck(1));
        s = play(s, new ReserveFromDeck(1));
        s = play(s, new ReserveFromDeck(2));
        s = play(s, new ReserveFromDeck(2));
        s = play(s, new TakeGems(TokenSet.of(Gem.RED, 2)));
        s = play(s, new TakeGems(TokenSet.of(1, 1, 1)));
        s = play(s, new TakeGems(TokenSet.of(Gem.BLACK, 2)));
        s = play(s, new TakeGems(TokenSet.of(1, 1, 1)));
        assertEquals(0, s.currentPlayer());
        assertEquals(TokenSet.of(1, 1, 1, 2, 2, 2), s.current().tokens());

        GameState acted = Rules.afterAction(s, new TakeGems(TokenSet.of(0, 0, 1, 1, 1)));
        int excess = Rules.excessTokens(acted);
        assertEquals(2, excess);
        TokenSet discards = AiPlayer.chooseDiscards(acted, 0, excess, AiPlayer.knownCards(s, 0));
        assertEquals(2, discards.total());
        assertEquals(0, discards.get(Gem.GOLD));
        assertTrue(acted.current().tokens().covers(discards));
    }

    private static GameState play(GameState state, Action action) {
        return Rules.apply(state, Turn.of(action));
    }

    @Test
    void botsNeverUseCardsTheyCannotSee() {
        GameState s = GameState.newGame(List.of("A", "B"), 11);
        Set<Integer> known = AiPlayer.knownCards(s, 0);
        assertEquals(12, known.size());
        for (int tier = 1; tier <= 3; tier++) {
            s.deck(tier).forEach(card -> assertFalse(known.contains(card.id())));
        }
        // After B reserves blind, A still does not know the card; B does.
        GameState afterA = Rules.apply(s, Turn.of(new TakeGems(TokenSet.of(1, 1, 1))));
        GameState afterB = Rules.apply(afterA, Turn.of(new ReserveFromDeck(3)));
        int hidden = afterB.player(1).reserved().getFirst().card().id();
        assertFalse(AiPlayer.knownCards(afterB, 0).contains(hidden));
        assertTrue(AiPlayer.knownCards(afterB, 1).contains(hidden));
    }

    @Test
    void rankedTurnsAreLegalBestFirstAndTheSameEveryTime() {
        GameState state = GameState.newGame(List.of("Ada", "Bo", "Cy"), 21);
        for (int turn = 0; turn < 12; turn++) {
            state = Rules.apply(state, new AiPlayer(Difficulty.NORMAL, turn).chooseTurn(state));
        }
        AiPlayer hard = new AiPlayer(Difficulty.HARD, 5);
        List<AiPlayer.RankedTurn> ranked = hard.rankTurns(state, 3);
        assertEquals(3, ranked.size());
        for (int i = 1; i < ranked.size(); i++) {
            assertTrue(ranked.get(i - 1).score() >= ranked.get(i).score(), "best first");
        }
        for (AiPlayer.RankedTurn option : ranked) {
            Rules.apply(state, option.turn()); // throws if illegal
        }
        assertEquals(ranked, new AiPlayer(Difficulty.HARD, 99).rankTurns(state, 3), "no randomness");
        assertEquals(1, new AiPlayer(Difficulty.NORMAL, 1).rankTurns(state, 1).size());
    }
}
