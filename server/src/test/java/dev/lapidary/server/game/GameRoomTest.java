package dev.lapidary.server.game;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.Gem;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.Turn;
import dev.lapidary.core.TurnCodec;
import dev.lapidary.core.Action.TakeGems;
import dev.lapidary.net.Protocol;
import dev.lapidary.net.ProtocolException;
import dev.lapidary.online.GameSummary;
import dev.lapidary.online.GameSummary.SeatKind;
import dev.lapidary.online.GameSummary.Status;
import dev.lapidary.online.NewGame;
import dev.lapidary.server.LapidaryProperties;
import dev.lapidary.session.GameMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(30)
class GameRoomTest {

    private static final GameRoom.Timeouts TIMEOUTS =
            new GameRoom.Timeouts(Duration.ofMinutes(2), Duration.ofMinutes(30), Duration.ofMinutes(10));

    private static final String ADA = "192.0.2.1";
    private static final String BO = "192.0.2.2";
    private static final String CY = "192.0.2.3";

    private final ScheduledExecutorService computers = Executors.newSingleThreadScheduledExecutor();
    private final TestClock clock = new TestClock();

    @AfterEach
    void stop() {
        computers.shutdownNow();
    }

    /** A clock the test moves by hand. */
    private static final class TestClock extends Clock {
        private volatile Instant now = Instant.parse("2026-12-01T10:00:00Z");

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    /** Records what the room sends to one player. */
    private static final class FakePeer implements Peer {
        final BlockingQueue<String> lines = new LinkedBlockingQueue<>();
        volatile String closedBecause;
        /** Run on its own thread when START arrives, as a player who moves at once. */
        volatile Runnable onStart;

        @Override
        public void send(String line) {
            lines.add(line);
            Runnable reaction = onStart;
            if (reaction != null && line.startsWith(Protocol.START + " ")) {
                Thread.ofVirtual().start(reaction);
            }
        }

        @Override
        public void close(String reason) {
            closedBecause = reason;
        }

        /** The next line with this command, skipping others. */
        Protocol.Message next(String command) throws InterruptedException {
            while (true) {
                String line = lines.poll(5, TimeUnit.SECONDS);
                assertNotNull(line, "expected " + command);
                Protocol.Message message = Protocol.Message.parse(line);
                if (message.command().equals(command)) {
                    return message;
                }
            }
        }

        boolean received(String command) {
            return lines.stream().anyMatch(line -> line.startsWith(command + " "));
        }
    }

    private GameRoom room(GameMode mode, NewGame.Seat... seats) {
        return GameRoom.create("ABC234", new NewGame("Ada", mode.encode(), List.of(seats), true),
                Duration.ZERO, computers, clock);
    }

    private static FakePeer join(GameRoom room, String name) {
        FakePeer peer = new FakePeer();
        room.received(peer, Protocol.line(Protocol.HELLO, Protocol.VERSION, Protocol.encodeText(name)));
        return peer;
    }

    private static String chat(Protocol.Message message) {
        return Protocol.decodeText(message.field(0)) + ": " + Protocol.decodeText(message.field(1));
    }

    @Test
    void peopleTakeTheOpenSeatsInOrderAndTheGameStartsWhenTheLastArrives() throws Exception {
        GameRoom room = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.computerPlayer(Difficulty.HARD),
                NewGame.Seat.person());
        assertEquals("Ada's game", room.summary().title());
        assertEquals(List.of(SeatKind.OPEN, SeatKind.COMPUTER, SeatKind.OPEN),
                room.summary().seats().stream().map(GameSummary.Seat::kind).toList());

        FakePeer ada = join(room, "Ada");
        assertEquals(0, ada.next(Protocol.WELCOME).intField(0));
        Protocol.Message lobby = ada.next(Protocol.LOBBY);
        assertEquals("CLASSIC", lobby.field(0));
        assertEquals(List.of("Ada:REMOTE", "Beryl:AI", "~:OPEN"), lobby.fields().subList(1, 4));
        assertEquals(Status.WAITING, room.status());

        FakePeer bo = join(room, "Bo");
        assertEquals(2, bo.next(Protocol.WELCOME).intField(0));
        Protocol.Message adaStart = ada.next(Protocol.START);
        Protocol.Message boStart = bo.next(Protocol.START);
        assertEquals(adaStart.field(0), boStart.field(0), "everyone gets the same deal");
        assertEquals(0, adaStart.intField(1));
        assertEquals(2, boStart.intField(1));
        assertEquals(List.of("Ada:HUMAN", "Beryl:AI-HARD", "Bo:HUMAN"), adaStart.fields().subList(3, 6));
        assertEquals(Status.PLAYING, room.status());
        assertEquals(List.of("Ada", "Beryl", "Bo"),
                room.summary().seats().stream().map(GameSummary.Seat::name).toList());
        assertEquals(2, room.people());
    }

    @Test
    void latecomersAndOtherVersionsAreTurnedAway() throws Exception {
        GameRoom room = room(GameMode.duel(false), NewGame.Seat.person(), NewGame.Seat.computerPlayer(Difficulty.EASY));
        FakePeer old = new FakePeer();
        room.received(old, Protocol.line(Protocol.HELLO, "LAPIDARY-1", "Old"));
        assertTrue(Protocol.decodeText(old.next(Protocol.REJECT).field(0)).contains(Protocol.VERSION));
        assertNotNull(old.closedBecause);

        join(room, "Ada").next(Protocol.START);
        FakePeer late = join(room, "Late");
        assertEquals("The game has already started.", Protocol.decodeText(late.next(Protocol.REJECT).field(0)));
        assertNotNull(late.closedBecause);
    }

    @Test
    void aConnectionMustSayHelloFirst() {
        GameRoom room = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.person());
        assertThrows(ProtocolException.class, () -> room.received(new FakePeer(), "TURN T:WRB"));
    }

    @Test
    void movesAreCheckedAndRelayedToEveryone() throws Exception {
        GameRoom room = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.person());
        FakePeer ada = join(room, "Ada");
        FakePeer bo = join(room, "Bo");
        ada.next(Protocol.START);
        bo.next(Protocol.START);

        String move = TurnCodec.encode(Turn.of(new TakeGems(TokenSet.ofEach(List.of(Gem.WHITE, Gem.BLUE, Gem.RED)))));
        room.received(bo, Protocol.line(Protocol.TURN, move));
        assertEquals("It is not your turn.", Protocol.decodeText(bo.next(Protocol.DENIED).field(0)));

        room.received(ada, Protocol.line(Protocol.TURN, "nonsense"));
        assertTrue(Protocol.decodeText(ada.next(Protocol.DENIED).field(0)).startsWith("Malformed move"));

        room.received(ada, Protocol.line(Protocol.TURN, move));
        assertEquals(List.of("0", move), ada.next(Protocol.TURN).fields());
        assertEquals(List.of("0", move), bo.next(Protocol.TURN).fields());
        assertFalse(ada.received(Protocol.DENIED));
    }

    @Test
    void chatReachesEveryoneWithTheSendersName() throws Exception {
        GameRoom room = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.person(), NewGame.Seat.person());
        FakePeer ada = join(room, "Ada");
        FakePeer bo = join(room, "Bo");
        assertEquals(": Ada joined.", chat(ada.next(Protocol.CHAT)));
        assertEquals(": Bo joined.", chat(ada.next(Protocol.CHAT)));
        room.received(bo, Protocol.line(Protocol.CHAT, Protocol.encodeText("hello " + "x".repeat(500))));
        String heard;
        do {
            heard = chat(ada.next(Protocol.CHAT));
        } while (!heard.startsWith("Bo: "));
        assertEquals("Bo: ".length() + GameRoom.MAX_CHAT, heard.length(), "long messages are cut");
    }

    @Test
    void someoneLeavingTheLobbyFreesTheirSeat() throws Exception {
        GameRoom room = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.person(), NewGame.Seat.person());
        FakePeer ada = join(room, "Ada");
        FakePeer bo = join(room, "Bo");
        bo.next(Protocol.WELCOME);
        room.left(bo, false);
        String left;
        do {
            left = chat(ada.next(Protocol.CHAT));
        } while (!left.contains("left"));
        assertEquals(": Bo left.", left);
        assertEquals(SeatKind.OPEN, room.summary().seats().get(1).kind());

        FakePeer cy = join(room, "Cy");
        assertEquals(1, cy.next(Protocol.WELCOME).intField(0), "the freed seat is taken first");
    }

    @Test
    void someoneLeavingMidGameIsReplacedByAComputer() throws Exception {
        GameRoom room = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.person());
        FakePeer ada = join(room, "Ada");
        FakePeer bo = join(room, "Bo");
        ada.next(Protocol.START);
        room.left(bo, false);
        assertEquals(1, ada.next(Protocol.REPLACED).intField(0));
        assertEquals(SeatKind.COMPUTER, room.summary().seats().get(1).kind());

        String move = TurnCodec.encode(Turn.of(new TakeGems(TokenSet.ofEach(List.of(Gem.WHITE, Gem.BLUE, Gem.RED)))));
        room.received(ada, Protocol.line(Protocol.TURN, move));
        ada.next(Protocol.TURN);
        assertEquals("1", ada.next(Protocol.TURN).field(0), "the computer plays the empty seat");
    }

    @Test
    void theGameEndsWhenEveryoneHasLeft() throws Exception {
        GameRoom room = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.computerPlayer(Difficulty.EASY));
        FakePeer ada = join(room, "Ada");
        ada.next(Protocol.START);
        room.left(ada, true);
        assertTrue(room.isClosed());
        assertTrue(room.expire(clock.instant(), TIMEOUTS));
    }

    // ------------------------------------------------------------------ rejoining

    private static final String ADA_FIRST = TurnCodec.encode(Turn.of(new TakeGems(
            TokenSet.ofEach(List.of(Gem.WHITE, Gem.BLUE, Gem.RED)))));
    private static final String ADA_SECOND = TurnCodec.encode(Turn.of(new TakeGems(
            TokenSet.ofEach(List.of(Gem.GREEN, Gem.BLACK, Gem.WHITE)))));
    private static final String BO_MOVE = TurnCodec.encode(Turn.of(new TakeGems(
            TokenSet.ofEach(List.of(Gem.BLUE, Gem.RED, Gem.GREEN)))));

    private static FakePeer rejoin(GameRoom room, String token) {
        FakePeer peer = new FakePeer();
        room.received(peer, Protocol.line(Protocol.REJOIN, Protocol.VERSION, token));
        return peer;
    }

    @Test
    void aPlayerWhoseConnectionDropsTakesTheirSeatBackFromTheComputer() throws Exception {
        GameRoom room = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.person());
        FakePeer ada = join(room, "Ada");
        FakePeer bo = join(room, "Bo");
        String token = bo.next(Protocol.WELCOME).field(1);
        assertTrue(token.length() >= 22, "a secret no one can guess: " + token);
        ada.next(Protocol.START);

        room.received(ada, Protocol.line(Protocol.TURN, ADA_FIRST));
        room.left(bo, false);
        assertEquals(1, ada.next(Protocol.REPLACED).intField(0)); // skips Ada's own move, sent before it
        assertEquals("1", ada.next(Protocol.TURN).field(0), "the computer plays Bo's seat meanwhile");

        FakePeer back = rejoin(room, token);
        assertEquals(1, ada.next(Protocol.RETURNED).intField(0), "the others hear Bo is back");
        Protocol.Message resume = back.next(Protocol.RESUME);
        assertEquals(2, resume.intField(0), "the game so far: two moves");
        assertEquals(1, resume.intField(2), "Bo's own seat");
        assertEquals(GameMode.CLASSIC, Protocol.decodeMode(resume.field(3)));
        assertEquals(List.of("Ada:HUMAN", "Bo:HUMAN"), resume.fields().subList(4, 6));
        assertEquals(List.of("0", "1"), List.of(back.next(Protocol.TURN).field(0), back.next(Protocol.TURN).field(0)),
                "each move with the seat that played it");
        assertEquals(": Bo is back and plays again.", chat(back.next(Protocol.CHAT)));
        assertEquals(SeatKind.PERSON, room.summary().seats().get(1).kind());

        room.received(ada, Protocol.line(Protocol.TURN, ADA_SECOND));
        assertEquals("0", ada.next(Protocol.TURN).field(0));
        Thread.sleep(300); // the computer, with no delay, would have moved by now
        assertFalse(ada.received(Protocol.TURN), "the computer no longer plays Bo's seat");
        room.received(back, Protocol.line(Protocol.TURN, BO_MOVE));
        assertEquals("1", ada.next(Protocol.TURN).field(0), "Bo plays again");
        assertFalse(back.received(Protocol.DENIED));
    }

    @Test
    void whenNobodyElseIsConnectedTheGameWaitsForThePlayer() throws Exception {
        GameRoom room = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.computerPlayer(Difficulty.EASY));
        FakePeer ada = join(room, "Ada");
        String token = ada.next(Protocol.WELCOME).field(1);
        ada.next(Protocol.START);
        room.left(ada, false);
        assertFalse(room.isClosed(), "a dropped connection does not end the game");
        assertEquals(SeatKind.PERSON, room.summary().seats().getFirst().kind(), "no computer takes the seat");

        FakePeer back = rejoin(room, token);
        assertEquals(0, back.next(Protocol.RESUME).intField(0), "nothing was played meanwhile");
        room.received(back, Protocol.line(Protocol.TURN, ADA_FIRST));
        assertEquals("0", back.next(Protocol.TURN).field(0));
        assertEquals("1", back.next(Protocol.TURN).field(0), "and the computer answers");
        assertFalse(back.received(Protocol.DENIED));

        clock.advance(TIMEOUTS.idle().plusMinutes(1));
        room.left(back, false);
        assertTrue(room.expire(clock.instant(), TIMEOUTS), "a game nobody comes back to ends when idle");
    }

    @Test
    void aNewConnectionTakesTheSeatFromOneTheNetworkSilentlyDropped() throws Exception {
        GameRoom room = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.person());
        FakePeer ada = join(room, "Ada");
        FakePeer bo = join(room, "Bo");
        String token = bo.next(Protocol.WELCOME).field(1);
        ada.next(Protocol.START);

        FakePeer again = rejoin(room, token);
        again.next(Protocol.RESUME);
        assertEquals("You rejoined the game from another connection.", bo.closedBecause);
        room.left(bo, false); // the old connection's close arrives later and changes nothing
        assertEquals(SeatKind.PERSON, room.summary().seats().get(1).kind());
        assertFalse(ada.received(Protocol.REPLACED) || ada.received(Protocol.RETURNED), "no one noticed a thing");
        assertEquals(2, room.people());
    }

    @Test
    void onlyTheRightTokenInARunningGameTakesASeatBack() throws Exception {
        GameRoom room = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.person());
        FakePeer ada = join(room, "Ada");
        String token = ada.next(Protocol.WELCOME).field(1);

        FakePeer early = rejoin(room, token);
        assertEquals("The game has not started yet: join it again.",
                Protocol.decodeText(early.next(Protocol.REJECT).field(0)));

        join(room, "Bo");
        ada.next(Protocol.START);
        FakePeer stranger = rejoin(room, "AAAAAAAAAAAAAAAAAAAAAAAA");
        assertEquals("There is no seat in this game for you to take back.",
                Protocol.decodeText(stranger.next(Protocol.REJECT).field(0)));
        FakePeer old = new FakePeer();
        room.received(old, Protocol.line(Protocol.REJOIN, "LAPIDARY-3", token));
        assertTrue(Protocol.decodeText(old.next(Protocol.REJECT).field(0)).contains(Protocol.VERSION));

        room.close("Done.");
        FakePeer late = rejoin(room, token);
        assertEquals("The game has ended.", Protocol.decodeText(late.next(Protocol.REJECT).field(0)));
    }

    @Test
    void gamesThatNobodyJoinsOrPlaysExpire() throws Exception {
        GameRoom empty = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.person());
        clock.advance(Duration.ofMinutes(1));
        assertFalse(empty.expire(clock.instant(), TIMEOUTS));
        clock.advance(Duration.ofMinutes(2));
        assertTrue(empty.expire(clock.instant(), TIMEOUTS), "nobody came in time");

        GameRoom idle = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.person());
        FakePeer ada = join(idle, "Ada");
        join(idle, "Bo");
        ada.next(Protocol.START);
        clock.advance(Duration.ofMinutes(29));
        assertFalse(idle.expire(clock.instant(), TIMEOUTS));
        clock.advance(Duration.ofMinutes(2));
        assertTrue(idle.expire(clock.instant(), TIMEOUTS));
        assertEquals("The game was idle for too long.", Protocol.decodeText(ada.next(Protocol.END).field(0)));
        assertEquals("The game was idle for too long.", ada.closedBecause);

        GameRoom lobby = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.person());
        FakePeer waiting = join(lobby, "Cy");
        clock.advance(Duration.ofMinutes(29));
        assertFalse(lobby.expire(clock.instant(), TIMEOUTS), "someone is waiting for a second player");
        clock.advance(Duration.ofMinutes(2));
        assertTrue(lobby.expire(clock.instant(), TIMEOUTS), "a lobby cannot wait forever");
        assertEquals("Not enough players joined in time.", waiting.closedBecause);
    }

    @Test
    void aMoveSentTheMomentTheGameStartsIsAccepted() throws Exception {
        GameRoom room = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.person());
        String move = TurnCodec.encode(Turn.of(new TakeGems(TokenSet.ofEach(List.of(Gem.WHITE, Gem.BLUE, Gem.RED)))));
        FakePeer ada = join(room, "Ada");
        ada.onStart = () -> room.received(ada, Protocol.line(Protocol.TURN, move));
        join(room, "Bo");
        ada.next(Protocol.START);
        assertEquals("0", ada.next(Protocol.TURN).field(0), "Ada's first move is played");
        assertFalse(ada.received(Protocol.DENIED));
    }

    @Test
    void namesAreCleanedShortenedAndMadeUnique() throws Exception {
        GameRoom room = room(GameMode.CLASSIC, NewGame.Seat.person(), NewGame.Seat.person(), NewGame.Seat.person(),
                NewGame.Seat.person());
        join(room, "Ada");
        join(room, "ada");
        join(room, "  \u0007 ");
        join(room, "A very long name indeed, far too long");
        assertEquals(List.of("Ada", "ada 2", "Player 3", "A very long name ind"),
                room.summary().seats().stream().map(GameSummary.Seat::name).toList());
    }

    @Test
    void requestsThatAreNotPlayableGamesAreRefused() {
        assertEquals("Unknown game: CHESS", assertThrows(IllegalArgumentException.class,
                () -> GameRoom.create("X", new NewGame("Ada", "CHESS", List.of(NewGame.Seat.person()), true),
                        Duration.ZERO, computers, clock)).getMessage());
        assertEquals("This game needs 2 to 4 seats.", assertThrows(IllegalArgumentException.class,
                () -> room(GameMode.CLASSIC, NewGame.Seat.person())).getMessage());
        assertEquals("This game needs exactly 2 seats.", assertThrows(IllegalArgumentException.class,
                () -> room(GameMode.duel(true), NewGame.Seat.person(), NewGame.Seat.person(),
                        NewGame.Seat.person())).getMessage());
        assertEquals("At least one seat must be for a person.", assertThrows(IllegalArgumentException.class,
                () -> room(GameMode.CLASSIC, NewGame.Seat.computerPlayer(Difficulty.EASY),
                        NewGame.Seat.computerPlayer(Difficulty.HARD))).getMessage());
    }

    @Test
    void theRegistryListsPublicGamesFindsPrivateOnesAndKeepsToItsLimit() {
        LapidaryProperties defaults = LapidaryProperties.defaults();
        LapidaryProperties two = new LapidaryProperties("Test", 2, 10, Duration.ZERO, 1, defaults.joinTimeout(),
                defaults.idleTimeout(), defaults.finishedTimeout(), defaults.pingInterval());
        GameRegistry registry = new GameRegistry(two, clock);
        try {
            String mode = GameMode.CLASSIC.encode();
            List<NewGame.Seat> seats = List.of(NewGame.Seat.person(), NewGame.Seat.person());
            GameSummary open = registry.create(new NewGame("Ada", mode, seats, true), ADA);
            GameSummary secret = registry.create(new NewGame("Bo", mode, seats, false), BO);
            assertEquals(6, secret.code().length());
            assertEquals(List.of(open.code()), registry.listed().stream().map(GameSummary::code).toList());
            assertEquals(secret, registry.summary(secret.code().toLowerCase()));
            assertThrows(GameNotFoundException.class, () -> registry.summary("NOPE99"));
            assertThrows(ServerFullException.class, () -> registry.create(new NewGame("Cy", mode, seats, true), CY));

            clock.advance(Duration.ofMinutes(3));
            registry.sweep();
            assertEquals(0, registry.games(), "nobody joined either game");
            assertNull(registry.find(open.code()).orElse(null));
            registry.create(new NewGame("Cy", mode, seats, true), CY);
        } finally {
            registry.destroy();
        }
    }

    @Test
    void oneClientCannotFillTheServer() {
        LapidaryProperties defaults = LapidaryProperties.defaults();
        LapidaryProperties limited = new LapidaryProperties("Test", 10, 2, Duration.ZERO, 1, defaults.joinTimeout(),
                defaults.idleTimeout(), defaults.finishedTimeout(), defaults.pingInterval());
        GameRegistry registry = new GameRegistry(limited, clock);
        try {
            NewGame request = new NewGame("Ada", GameMode.CLASSIC.encode(),
                    List.of(NewGame.Seat.person(), NewGame.Seat.person()), true);
            registry.create(request, ADA);
            registry.create(request, ADA);
            TooManyGamesException tooMany = assertThrows(TooManyGamesException.class,
                    () -> registry.create(request, ADA));
            assertEquals("You already have 2 games open on this server. Finish or leave one first.",
                    tooMany.getMessage());
            registry.create(request, BO);

            clock.advance(Duration.ofMinutes(3));
            registry.sweep();
            registry.create(request, ADA);
            assertEquals(1, registry.games(), "Ada may create games again once hers have ended");
        } finally {
            registry.destroy();
        }
    }

    @Test
    void aGameThatAskedForCommentaryHearsIt() throws Exception {
        dev.lapidary.assistant.LanguageModel writer = (prompt, onText) -> "Here we go!";
        dev.lapidary.server.commentary.Commentary commentary = new dev.lapidary.server.commentary.Commentary(writer,
                dev.lapidary.server.commentary.CommentaryProperties.defaults(), clock, Runnable::run);
        GameRoom room = GameRoom.create("ABC234", new NewGame("Ada", GameMode.CLASSIC.encode(),
                List.of(NewGame.Seat.person(), NewGame.Seat.computerPlayer(Difficulty.EASY)), true, true),
                Duration.ZERO, computers, clock, commentary);
        assertTrue(room.summary().commentary());
        FakePeer ada = join(room, "Ada");
        ada.next(Protocol.START);
        assertEquals("Here we go!", Protocol.decodeText(ada.next(Protocol.COMMENT).field(0)));

        GameRoom unoffered = GameRoom.create("ABC235", new NewGame("Ada", GameMode.CLASSIC.encode(),
                List.of(NewGame.Seat.person(), NewGame.Seat.computerPlayer(Difficulty.EASY)), true, true),
                Duration.ZERO, computers, clock, dev.lapidary.server.commentary.Commentary.none(clock));
        assertFalse(unoffered.summary().commentary(), "asked for, but the server has no key");
    }
}
