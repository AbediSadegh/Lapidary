package dev.lapidary.session;

import dev.lapidary.ai.AiPlayer;
import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.Action.TakeGems;
import dev.lapidary.core.GameState;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.Turn;
import org.junit.jupiter.api.Test;

import java.time.Duration;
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
}
