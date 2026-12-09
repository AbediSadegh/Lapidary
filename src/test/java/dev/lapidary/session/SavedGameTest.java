package dev.lapidary.session;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.Expansion;
import dev.lapidary.core.GameState;
import dev.lapidary.duel.DuelState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SavedGameTest {

    private static final List<Seat> SEATS = List.of(Seat.human("Zoë = #1: \"the\\best\""),
            Seat.ai("Beryl", Difficulty.HARD), Seat.ai("Citrine!", Difficulty.EASY));

    static Stream<GameMode> modes() {
        return Stream.of(GameMode.CLASSIC, GameMode.classic(EnumSet.allOf(Expansion.class)), GameMode.DUEL,
                GameMode.duel(true));
    }

    private static List<Seat> seatsFor(GameMode mode) {
        return SEATS.subList(0, Math.min(SEATS.size(), mode.maxPlayers()));
    }

    /** A session that has already played {@code count} moves chosen by computer players. */
    private static LocalSession<?, ?> midGame(GameMode mode, long seed, int count) {
        return midGame(Rulesets.of(mode), seatsFor(mode), seed, count);
    }

    private static <S, M> LocalSession<S, M> midGame(Ruleset<S, M> ruleset, List<Seat> seats, long seed, int count) {
        S state = ruleset.newGame(seats.stream().map(Seat::name).toList(), seed);
        List<M> moves = new ArrayList<>();
        Ruleset.Bot<S, M> bot = ruleset.bot(Difficulty.NORMAL, seed);
        while (moves.size() < count && !ruleset.isGameOver(state)) {
            M move = bot.choose(state);
            state = ruleset.apply(state, move);
            moves.add(move);
        }
        return LocalSession.resume(ruleset, seats, seed, moves, Duration.ZERO);
    }

    /** Everything that matters about a position, comparable with equals. */
    private static Object fingerprint(Object state) {
        return switch (state) {
            case GameState s -> List.of(s.players(), s.bank(), s.turnsPlayed(), s.currentPlayer(), s.patrons());
            case DuelState s -> List.of(s.players(), s.board(), s.bag(), s.moves(), s.pyramid(1), s.pyramid(2),
                    s.pyramid(3), s.royals(), s.market(), s.tablePrivileges());
            default -> throw new AssertionError(state);
        };
    }

    @ParameterizedTest
    @MethodSource("modes")
    void aRestoredGameIsExactlyTheSavedOne(GameMode mode) {
        LocalSession<?, ?> original = midGame(mode, 17, 40);
        SavedGame saved = SavedGame.decode(SavedGame.of(original).encode());
        assertEquals(mode, saved.mode());
        assertEquals(seatsFor(mode), saved.seats(), "names with any characters survive");
        assertEquals(40, saved.moves().size());

        LocalSession<?, ?> restored = saved.restore(Duration.ZERO);
        assertEquals(fingerprint(original.state()), fingerprint(restored.state()));
        assertEquals(original.moves().size(), restored.moves().size());
        assertEquals(original.viewerSeat(), restored.viewerSeat());
        assertEquals(progress(original), saved.progress());
    }

    @SuppressWarnings("unchecked")
    private static LocalSession<Object, Object> cast(LocalSession<?, ?> session) {
        return (LocalSession<Object, Object>) session;
    }

    @Test
    void encodingRoundTripsEveryField() {
        SavedGame game = new SavedGame(GameMode.duel(true), List.of(Seat.human("Ada"), Seat.ai("B", Difficulty.EASY)),
                -42, List.of("x", "y"), Instant.parse("2026-12-10T10:15:30Z"), "Turn 3");
        assertEquals(game, SavedGame.decode(game.encode()));
        SavedGame fresh = new SavedGame(GameMode.CLASSIC, List.of(Seat.human("Ada"), Seat.human("Bo")), 1, List.of(),
                Instant.EPOCH, "Round 1");
        assertEquals(fresh, SavedGame.decode(fresh.encode()), "a game without moves yet");
        assertTrue(fresh.describe().contains("Ada, Bo"));
    }

    @Test
    void damagedOrForeignSavesAreRejected() {
        String good = SavedGame.of(midGame(GameMode.CLASSIC, 3, 12)).encode();
        assertThrows(IllegalArgumentException.class, () -> SavedGame.decode("hello"));
        assertThrows(IllegalArgumentException.class, () -> SavedGame.decode(good.replace(SavedGame.FORMAT, "lapidary-save-0")));
        assertThrows(IllegalArgumentException.class, () -> SavedGame.decode(good.replaceAll("(?m)^seed=.*$", "")));
        assertThrows(IllegalArgumentException.class, () -> SavedGame.decode(good.replaceAll("(?m)^seed=.*$", "seed=x")));

        // A save whose moves were edited no longer replays.
        SavedGame saved = SavedGame.decode(good);
        List<String> moves = new ArrayList<>(saved.moves());
        moves.set(5, moves.get(4));
        SavedGame edited = new SavedGame(saved.mode(), saved.seats(), saved.seed(), moves, saved.savedAt(), saved.progress());
        assertThrows(IllegalArgumentException.class, () -> edited.restore(Duration.ZERO));
        SavedGame garbled = new SavedGame(saved.mode(), saved.seats(), saved.seed(), List.of("nonsense"),
                saved.savedAt(), saved.progress());
        assertThrows(IllegalArgumentException.class, () -> garbled.restore(Duration.ZERO));
    }

    @Test
    void networkSeatsCannotBeSaved() {
        assertThrows(IllegalArgumentException.class, () -> new SavedGame(GameMode.CLASSIC,
                List.of(Seat.human("A"), Seat.remote("B")), 1, List.of(), Instant.EPOCH, ""));
        assertThrows(IllegalArgumentException.class, () -> new SavedGame(GameMode.DUEL,
                List.of(Seat.human("A"), Seat.human("B"), Seat.human("C")), 1, List.of(), Instant.EPOCH, ""));
    }

    /** Records what the saver writes. */
    private static final class Recorder implements AutoSaver.Target {
        final List<SavedGame> saves = new CopyOnWriteArrayList<>();
        final List<String> events = new CopyOnWriteArrayList<>();

        @Override
        public void store(SavedGame game) {
            saves.add(game);
            events.add("save " + game.moves().size());
        }

        @Override
        public void clear() {
            events.add("clear");
        }
    }

    @ParameterizedTest
    @MethodSource("modes")
    @Timeout(60)
    void theAutoSaverFollowsAWholeGameAndClearsItAtTheEnd(GameMode mode) throws Exception {
        List<Seat> computers = List.of(Seat.ai("A", Difficulty.EASY), Seat.ai("B", Difficulty.EASY));
        LocalSession<?, ?> session = new LocalSession<>(Rulesets.of(mode), computers, 99, Duration.ZERO);
        CountDownLatch over = new CountDownLatch(1);
        watchForEnd(session, over);
        Recorder recorder = new Recorder();
        AutoSaver<?, ?> saver = AutoSaver.attach(session, recorder);
        try {
            session.start();
            assertTrue(over.await(50, TimeUnit.SECONDS));
        } finally {
            saver.close();
            session.close();
        }
        assertEquals("save 0", recorder.events.getFirst(), "the deal is saved before the first move");
        assertEquals("clear", recorder.events.getLast(), "a finished game leaves no save");
        for (int i = 1; i < recorder.saves.size(); i++) {
            assertEquals(recorder.saves.get(i - 1).moves().size() + 1, recorder.saves.get(i).moves().size(),
                    "one save per move, in order");
        }

        // Any of the saves resumes, and the resumed game plays on to the end.
        SavedGame middle = recorder.saves.get(recorder.saves.size() / 2);
        LocalSession<?, ?> resumed = middle.restore(Duration.ZERO);
        CountDownLatch resumedOver = new CountDownLatch(1);
        watchForEnd(resumed, resumedOver);
        resumed.start();
        assertTrue(resumedOver.await(50, TimeUnit.SECONDS));
        resumed.close();
    }

    private static <S, M> void watchForEnd(LocalSession<S, M> session, CountDownLatch over) {
        session.addListener(new SessionListener<>() {
            @Override
            public void turnPlayed(S before, M move, S after, List<String> log) {
                if (session.ruleset().isGameOver(after)) {
                    over.countDown();
                }
            }
        });
    }

    @Test
    void lengthAndProgressDescribeTheGame() {
        LocalSession<?, ?> classic = midGame(GameMode.CLASSIC, 5, 7);
        assertEquals("Round 3", progress(classic), "7 turns by 3 players: the third round is under way");
        assertEquals(3, length(classic));
        LocalSession<?, ?> duel = midGame(GameMode.DUEL, 5, 0);
        assertEquals("Turn 1", progress(duel));
        assertEquals(0, length(duel));
    }

    private static String progress(LocalSession<?, ?> session) {
        LocalSession<Object, Object> s = cast(session);
        return s.ruleset().progress(s.state());
    }

    private static int length(LocalSession<?, ?> session) {
        LocalSession<Object, Object> s = cast(session);
        return s.ruleset().length(s.state());
    }
}
