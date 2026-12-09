package dev.lapidary.server;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.Expansion;
import dev.lapidary.core.GameState;
import dev.lapidary.duel.DuelState;
import dev.lapidary.net.ClientSession;
import dev.lapidary.net.NetworkClient;
import dev.lapidary.net.Protocol;
import dev.lapidary.online.GameSummary;
import dev.lapidary.online.NewGame;
import dev.lapidary.online.OnlineClient;
import dev.lapidary.online.OnlineException;
import dev.lapidary.online.ServerAddress;
import dev.lapidary.online.ServerInfo;
import dev.lapidary.session.GameMode;
import dev.lapidary.session.Ruleset;
import dev.lapidary.session.Seat;
import dev.lapidary.session.SeatKind;
import dev.lapidary.session.SessionListener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plays whole games on a running server with the same client the desktop game uses: the HTTP API
 * to create and find games, then the game protocol over WebSockets.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"lapidary.computer-delay=0ms", "lapidary.name=Test server"})
@Timeout(120)
class OnlineServerTest {

    @Value("${local.server.port}")
    private int port;

    private OnlineClient online;
    private final List<AutoCloseable> resources = new ArrayList<>();

    @BeforeEach
    void connect() {
        online = new OnlineClient(ServerAddress.parse("localhost:" + port));
    }

    @AfterEach
    void closeAll() throws Exception {
        for (AutoCloseable resource : resources.reversed()) {
            resource.close();
        }
    }

    /** A player that records what happens and plays its own moves with a computer brain. */
    private static final class Player implements NetworkClient.Listener {
        final CompletableFuture<Integer> welcomed = new CompletableFuture<>();
        final CompletableFuture<String> rejected = new CompletableFuture<>();
        final CompletableFuture<ClientSession<?, ?>> started = new CompletableFuture<>();
        final CompletableFuture<List<Seat>> seatsChanged = new CompletableFuture<>();
        final CountDownLatch gameOver = new CountDownLatch(1);
        final List<String> denials = new CopyOnWriteArrayList<>();
        final List<String> chat = new CopyOnWriteArrayList<>();
        private final long seed;

        Player(long seed) {
            this.seed = seed;
        }

        @Override
        public void welcomed(int seat) {
            welcomed.complete(seat);
        }

        @Override
        public void lobbyChanged(GameMode mode, List<NetworkClient.LobbyEntry> entries) {
        }

        @Override
        public void rejected(String reason) {
            rejected.complete(reason);
        }

        @Override
        public void started(ClientSession<?, ?> session) {
            autoPlay(session);
            started.complete(session);
        }

        private <S, M> void autoPlay(ClientSession<S, M> session) {
            Ruleset.Bot<S, M> brain = session.ruleset().bot(Difficulty.NORMAL, seed);
            Runnable step = () -> Thread.ofVirtual().start(() -> {
                synchronized (brain) {
                    if (session.awaitingLocalTurn()) {
                        session.submit(brain.choose(session.state()));
                    }
                }
            });
            session.addListener(new SessionListener<S, M>() {
                @Override
                public void turnPlayed(S before, M move, S after, List<String> log) {
                    if (session.ruleset().isGameOver(after)) {
                        gameOver.countDown();
                    } else {
                        step.run();
                    }
                }

                @Override
                public void turnRejected(String reason) {
                    denials.add(reason);
                }

                @Override
                public void seatsChanged(List<Seat> seats) {
                    seatsChanged.complete(seats);
                }

                @Override
                public void message(String from, String text) {
                    chat.add(from + ": " + text);
                }
            });
            step.run();
        }

        @Override
        public void chat(String from, String text) {
            chat.add(from + ": " + text);
        }

        @Override
        public void disconnected(String reason) {
        }
    }

    private NetworkClient join(String code, String name, Player player) throws IOException {
        NetworkClient client = online.join(code, name, player);
        resources.add(client);
        return client;
    }

    private static <T> T await(CompletableFuture<T> future) throws Exception {
        return future.get(10, TimeUnit.SECONDS);
    }

    @Test
    void theServerDescribesItself() throws Exception {
        ServerInfo info = online.info();
        assertEquals("Test server", info.name());
        assertEquals(Protocol.VERSION, info.protocol());
    }

    @Test
    void twoPeopleAndAComputerPlayAWholeClassicGameWithEveryModule() throws Exception {
        GameMode mode = GameMode.classic(EnumSet.allOf(Expansion.class));
        GameSummary game = online.create(new NewGame("Ada", mode.encode(), List.of(NewGame.Seat.person(),
                NewGame.Seat.computerPlayer(Difficulty.HARD), NewGame.Seat.person()), true));
        assertEquals(GameSummary.Status.WAITING, game.status());
        assertEquals(2, game.openSeats());
        assertTrue(online.games().stream().anyMatch(g -> g.code().equals(game.code())), "listed publicly");

        Player ada = new Player(1);
        Player bo = new Player(2);
        join(game.code(), "Ada", ada);
        assertEquals(0, await(ada.welcomed));
        join(game.code().toLowerCase(), "Bo", bo);
        assertEquals(2, await(bo.welcomed));

        ClientSession<?, ?> adaSession = await(ada.started);
        ClientSession<?, ?> boSession = await(bo.started);
        assertEquals(List.of(SeatKind.LOCAL_HUMAN, SeatKind.AI, SeatKind.REMOTE),
                adaSession.seats().stream().map(Seat::kind).toList());
        assertEquals(Difficulty.HARD, adaSession.seats().get(1).difficulty(), "people see the computer's difficulty");
        assertEquals(mode, adaSession.ruleset().mode());

        assertTrue(ada.gameOver.await(90, TimeUnit.SECONDS), "the game should finish");
        assertTrue(bo.gameOver.await(10, TimeUnit.SECONDS));
        GameState adaView = (GameState) adaSession.state();
        GameState boView = (GameState) boSession.state();
        assertTrue(adaView.isGameOver());
        assertEquals(adaView.players(), boView.players(), "both players saw the same game");
        assertEquals(adaView.bank(), boView.bank());
        assertEquals(adaView.winners(), boView.winners());
        assertTrue(ada.denials.isEmpty() && bo.denials.isEmpty(), ada.denials + " " + bo.denials);
        assertEquals(GameSummary.Status.FINISHED, online.game(game.code()).status());
    }

    @Test
    void aDuelWithTheCounterfeitersAgainstTheComputer() throws Exception {
        GameSummary game = online.create(new NewGame("Ada", GameMode.duel(true).encode(),
                List.of(NewGame.Seat.computerPlayer(Difficulty.NORMAL), NewGame.Seat.person()), false));
        Player ada = new Player(3);
        join(game.code(), "Ada", ada);
        assertEquals(1, await(ada.welcomed), "the first seat is the computer's");
        ClientSession<?, ?> session = await(ada.started);
        assertTrue(ada.gameOver.await(90, TimeUnit.SECONDS), "the duel should finish");
        assertTrue(((DuelState) session.state()).isGameOver());
        assertTrue(ada.denials.isEmpty(), ada.denials.toString());
    }

    @Test
    void privateGamesAreFoundOnlyByTheirCode() throws Exception {
        GameSummary game = online.create(new NewGame("Ada", GameMode.CLASSIC.encode(),
                List.of(NewGame.Seat.person(), NewGame.Seat.person()), false));
        assertFalse(online.games().stream().anyMatch(g -> g.code().equals(game.code())));
        assertEquals(game, online.game(" " + game.code().toLowerCase() + " "));
    }

    @Test
    void problemsAreExplainedToThePlayer() throws Exception {
        OnlineException tooFew = assertThrows(OnlineException.class, () -> online.create(new NewGame("Ada",
                GameMode.CLASSIC.encode(), List.of(NewGame.Seat.person()), true)));
        assertEquals(400, tooFew.status());
        assertEquals("This game needs 2 to 4 seats.", tooFew.getMessage());

        OnlineException missing = assertThrows(OnlineException.class, () -> online.game("NOPE99"));
        assertEquals(404, missing.status());
        assertEquals("There is no game with the code NOPE99.", missing.getMessage());

        for (String typo : List.of("ABC 234", "ABC#234", "", "ÄBC234")) {
            OnlineException badCode = assertThrows(OnlineException.class, () -> join(typo, "Ada", new Player(7)));
            assertEquals(400, badCode.status());
        }

        Player lost = new Player(4);
        join("NOPE99", "Ada", lost);
        assertEquals("There is no game with the code NOPE99.", await(lost.rejected));

        IOException nobodyHome = assertThrows(IOException.class,
                () -> new OnlineClient(ServerAddress.parse("localhost:1")).info());
        assertTrue(nobodyHome.getMessage().startsWith("Could not reach localhost:1."), nobodyHome.getMessage());
    }

    @Test
    void whenSomeoneLeavesAComputerTakesTheirSeatAndTheGameGoesOn() throws Exception {
        GameSummary game = online.create(new NewGame("Ada", GameMode.CLASSIC.encode(),
                List.of(NewGame.Seat.person(), NewGame.Seat.person()), true));
        Player ada = new Player(5);
        Player bo = new Player(6);
        join(game.code(), "Ada", ada);
        await(ada.welcomed);
        NetworkClient boClient = join(game.code(), "Bo", bo);
        await(ada.started);
        await(bo.started);

        boClient.close();
        List<Seat> seats = await(ada.seatsChanged);
        assertEquals(SeatKind.AI, seats.get(1).kind());
        assertTrue(ada.gameOver.await(90, TimeUnit.SECONDS), "the game goes on to the end");
    }

    @Test
    void theStatusPageAndHealthCheckAreServed() throws Exception {
        HttpClient http = HttpClient.newHttpClient();
        HttpResponse<String> page = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains("Play online"));
        HttpResponse<String> health = http.send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/actuator/health")).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, health.statusCode());
        assertTrue(health.body().contains("\"UP\""), health.body());
    }
}
