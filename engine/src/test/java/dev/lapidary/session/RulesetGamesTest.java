package dev.lapidary.session;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.Expansion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Whole games between computer players in every mode, through the generic ruleset interface. */
class RulesetGamesTest {

    static Stream<GameMode> modes() {
        List<GameMode> modes = new ArrayList<>();
        modes.add(GameMode.CLASSIC);
        for (Expansion e : Expansion.values()) {
            modes.add(GameMode.classic(Set.of(e)));
        }
        modes.add(GameMode.classic(EnumSet.of(Expansion.CITIES, Expansion.TRADING_POSTS)));
        modes.add(GameMode.classic(EnumSet.of(Expansion.ORIENT, Expansion.STRONGHOLDS)));
        modes.add(GameMode.classic(EnumSet.allOf(Expansion.class)));
        modes.add(GameMode.DUEL);
        modes.add(GameMode.duel(true));
        return modes.stream();
    }

    @ParameterizedTest
    @MethodSource("modes")
    void computerPlayersFinishGamesInEveryMode(GameMode mode) {
        Ruleset<?, ?> ruleset = Rulesets.of(mode);
        assertEquals(mode, ruleset.mode());
        for (int players = mode.minPlayers(); players <= mode.maxPlayers(); players++) {
            for (long seed = 1; seed <= 2; seed++) {
                play(ruleset, players, seed);
            }
        }
    }

    private static <S, M> void play(Ruleset<S, M> ruleset, int players, long seed) {
        List<String> names = List.of("A", "B", "C", "D").subList(0, players);
        S state = ruleset.newGame(names, seed);
        List<Ruleset.Bot<S, M>> bots = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            bots.add(ruleset.bot(Difficulty.values()[(int) ((i + seed) % 3)], seed * 7 + i));
        }
        List<String> log = new ArrayList<>();
        int moves = 0;
        while (!ruleset.isGameOver(state)) {
            assertTrue(++moves < 2_000, ruleset.mode() + " should end");
            M move = bots.get(ruleset.currentPlayer(state)).choose(state);
            String text = ruleset.encode(move);
            assertFalse(text.contains(" "), text);
            M decoded = ruleset.decode(text);
            assertEquals(move, decoded, text);
            S next = ruleset.apply(state, decoded);
            assertEquals(ruleset.moveCount(state) + 1, ruleset.moveCount(next));
            log.addAll(ruleset.describe(state, decoded, next));
            state = next;
        }
        assertFalse(ruleset.winners(state).isEmpty());
        assertTrue(log.getLast().startsWith("Game over"), log.getLast());
    }

    @Test
    void hardDuellistsBeatEasyOnes() {
        Ruleset<?, ?> ruleset = Rulesets.of(GameMode.duel(true));
        int wins = 0;
        for (long seed = 1; seed <= 12; seed++) {
            wins += hardWins(ruleset, seed) ? 1 : 0;
        }
        assertTrue(wins >= 8, "hard won " + wins + " of 12");
    }

    private static <S, M> boolean hardWins(Ruleset<S, M> ruleset, long seed) {
        int hardSeat = (int) (seed % 2);
        S state = ruleset.newGame(List.of("A", "B"), seed);
        List<Ruleset.Bot<S, M>> bots = List.of(
                ruleset.bot(hardSeat == 0 ? Difficulty.HARD : Difficulty.EASY, seed),
                ruleset.bot(hardSeat == 1 ? Difficulty.HARD : Difficulty.EASY, seed + 1));
        while (!ruleset.isGameOver(state)) {
            state = ruleset.apply(state, bots.get(ruleset.currentPlayer(state)).choose(state));
        }
        return ruleset.winners(state).equals(List.of(hardSeat));
    }

    @Test
    void rulesetsMatchTheirModes() {
        assertEquals(GameMode.Family.DUEL, Rulesets.of(GameMode.DUEL).mode().family());
        assertEquals(EnumSet.of(Expansion.ORIENT), Rulesets.of(GameMode.classic(Set.of(Expansion.ORIENT))).mode().expansions());
    }
}
