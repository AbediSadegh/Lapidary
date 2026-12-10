package dev.lapidary.session;

import dev.lapidary.ai.AiPlayer;
import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.Action.TakeGems;
import dev.lapidary.core.GameState;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.Turn;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalSessionTest {

    @Test
    void computerPlayersPlayAWholeGame() throws InterruptedException {
        List<Seat> seats = List.of(Seat.ai("A", Difficulty.NORMAL), Seat.ai("B", Difficulty.EASY),
                Seat.ai("C", Difficulty.HARD));
        CountDownLatch over = new CountDownLatch(1);
        List<String> log = new CopyOnWriteArrayList<>();
        try (LocalSession<GameState, Turn> session = new LocalSession<>(new ClassicRuleset(), seats, 9, Duration.ZERO)) {
            session.addListener(new SessionListener<GameState, Turn>() {
                @Override
                public void turnPlayed(GameState before, Turn turn, GameState after, List<String> lines) {
                    log.addAll(lines);
                    if (after.isGameOver()) {
                        over.countDown();
                    }
                }
            });
            session.start();
            assertTrue(over.await(60, TimeUnit.SECONDS), "game should finish");
            assertTrue(session.state().isGameOver());
            assertFalse(session.awaitingLocalTurn());
            assertTrue(log.getLast().startsWith("Game over."));
        }
    }

    @Test
    void hotSeatHumansTakeTurnsAndTheViewerFollows() {
        List<Seat> seats = List.of(Seat.human("Ada"), Seat.human("Bo"));
        try (LocalSession<GameState, Turn> session = new LocalSession<>(new ClassicRuleset(), seats, 1, Duration.ZERO)) {
            session.start();
            assertTrue(session.awaitingLocalTurn());
            assertEquals(0, session.viewerSeat());
            session.submit(Turn.of(new TakeGems(TokenSet.of(1, 1, 1))));
            assertEquals(1, session.state().currentPlayer());
            assertEquals(1, session.viewerSeat());
        }
    }

    @Test
    void listenersAreToldWhenPlayBegins() {
        List<GameState> started = new CopyOnWriteArrayList<>();
        try (LocalSession<GameState, Turn> session = new LocalSession<>(new ClassicRuleset(), List.of(Seat.human("Ada"), Seat.human("Bo")), 1, Duration.ZERO)) {
            session.addListener(new SessionListener<GameState, Turn>() {
                @Override
                public void started(GameState state) {
                    started.add(state);
                }
            });
            assertFalse(session.awaitingLocalTurn(), "no input before the game starts");
            session.start();
            session.start(); // idempotent
            assertEquals(List.of(session.state()), started);
            assertTrue(session.awaitingLocalTurn());
        }
    }

    @Test
    void illegalTurnsAreReportedAndChangeNothing() {
        List<String> rejections = new CopyOnWriteArrayList<>();
        try (LocalSession<GameState, Turn> session = new LocalSession<>(new ClassicRuleset(), List.of(Seat.human("Ada"), Seat.human("Bo")), 1, Duration.ZERO)) {
            session.addListener(new SessionListener<GameState, Turn>() {
                @Override
                public void turnRejected(String reason) {
                    rejections.add(reason);
                }
            });
            session.start();
            GameState before = session.state();
            session.submit(Turn.of(new TakeGems(TokenSet.of(3, 0, 0))));
            assertEquals(1, rejections.size());
            assertEquals(before, session.state());
        }
    }

    @Test
    void humansCannotMoveForComputerPlayers() throws InterruptedException {
        List<String> rejections = new CopyOnWriteArrayList<>();
        List<Seat> seats = List.of(Seat.ai("Bot", Difficulty.NORMAL), Seat.human("Ada"));
        try (LocalSession<GameState, Turn> session = new LocalSession<>(new ClassicRuleset(), seats, 1, Duration.ofSeconds(30))) {
            session.addListener(new SessionListener<GameState, Turn>() {
                @Override
                public void turnRejected(String reason) {
                    rejections.add(reason);
                }
            });
            session.start();
            assertFalse(session.awaitingLocalTurn());
            GameState state = session.state();
            session.submit(new AiPlayer(Difficulty.EASY, 1).chooseTurn(state));
            assertEquals(List.of("It is not your turn."), rejections);
            assertEquals(0, session.state().turnsPlayed());
        }
    }

    @Test
    void replacingASeatWithAiKeepsTheGameGoing() throws InterruptedException {
        List<Seat> seats = List.of(Seat.ai("Bot", Difficulty.NORMAL), Seat.remote("Gone"));
        CountDownLatch over = new CountDownLatch(1);
        try (LocalSession<GameState, Turn> session = new LocalSession<>(new ClassicRuleset(), seats, 3, Duration.ZERO)) {
            session.addListener(new SessionListener<GameState, Turn>() {
                @Override
                public void turnPlayed(GameState before, Turn turn, GameState after, List<String> log) {
                    if (after.isGameOver()) {
                        over.countDown();
                    }
                }
            });
            session.start();
            session.replaceWithAi(1, Difficulty.EASY);
            assertEquals(SeatKind.AI, session.seats().get(1).kind());
            assertTrue(over.await(60, TimeUnit.SECONDS));
        }
    }

    /** The classic game, with computer players that wait to be told before they answer. */
    private static final class HeldBots implements Ruleset<GameState, Turn> {
        private final ClassicRuleset rules = new ClassicRuleset();
        final CountDownLatch thinking = new CountDownLatch(1);
        final CountDownLatch answer = new CountDownLatch(1);

        @Override
        public Bot<GameState, Turn> bot(Difficulty difficulty, long seed) {
            Bot<GameState, Turn> real = rules.bot(difficulty, seed);
            return state -> {
                thinking.countDown();
                try {
                    answer.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return real.choose(state);
            };
        }

        // Everything else is the classic game's.
        @Override public GameMode mode() { return rules.mode(); }
        @Override public GameState newGame(List<String> names, long seed) { return rules.newGame(names, seed); }
        @Override public GameState apply(GameState state, Turn move) { return rules.apply(state, move); }
        @Override public int currentPlayer(GameState state) { return rules.currentPlayer(state); }
        @Override public int moveCount(GameState state) { return rules.moveCount(state); }
        @Override public boolean isGameOver(GameState state) { return rules.isGameOver(state); }
        @Override public List<Integer> winners(GameState state) { return rules.winners(state); }
        @Override public int points(GameState state, int seat) { return rules.points(state, seat); }
        @Override public int length(GameState state) { return rules.length(state); }
        @Override public String progress(GameState state) { return rules.progress(state); }
        @Override public List<String> describe(GameState before, Turn move, GameState after) {
            return rules.describe(before, move, after);
        }
        @Override public String encode(Turn move) { return rules.encode(move); }
        @Override public Turn decode(String text) { return rules.decode(text); }
    }

    @Test
    void aSeatHandedBackToItsPlayerIsNoLongerPlayedByTheComputer() throws InterruptedException {
        HeldBots rules = new HeldBots();
        List<String> messages = new CopyOnWriteArrayList<>();
        List<List<Seat>> seatChanges = new CopyOnWriteArrayList<>();
        Turn adaFirst = Turn.of(new TakeGems(TokenSet.of(1, 1, 1)));
        try (LocalSession<GameState, Turn> session = new LocalSession<>(rules, List.of(Seat.remote("Ada"),
                Seat.remote("Bo")), 3, Duration.ZERO)) {
            session.addListener(new SessionListener<GameState, Turn>() {
                @Override
                public void message(String from, String text) {
                    messages.add(text);
                }

                @Override
                public void seatsChanged(List<Seat> seats) {
                    seatChanges.add(seats);
                }
            });
            session.start();
            session.submitRemote(0, adaFirst);
            session.replaceWithAi(1, Difficulty.EASY);
            assertTrue(rules.thinking.await(10, TimeUnit.SECONDS), "the computer is thinking about Bo's turn");

            List<List<Turn>> caughtUp = new ArrayList<>();
            session.returnToPlayer(1, caughtUp::add);
            assertEquals(List.of(List.of(adaFirst)), caughtUp, "Bo gets every move so far");
            assertEquals(SeatKind.REMOTE, session.seats().get(1).kind());
            assertEquals(SeatKind.REMOTE, seatChanges.getLast().get(1).kind());
            assertEquals("Bo is back and plays again.", messages.getLast());

            rules.answer.countDown(); // the computer finishes thinking: too late
            Thread.sleep(200);
            assertEquals(1, session.state().turnsPlayed(), "its move was dropped");
            session.submitRemote(1, Turn.of(new TakeGems(TokenSet.of(0, 1, 1, 1))));
            assertEquals(2, session.state().turnsPlayed(), "Bo plays his own turn");

            int notices = messages.size();
            session.returnToPlayer(0, moves -> assertEquals(2, moves.size()));
            assertEquals(notices, messages.size(), "a seat its player never lost changes nothing");
        }
    }
}
