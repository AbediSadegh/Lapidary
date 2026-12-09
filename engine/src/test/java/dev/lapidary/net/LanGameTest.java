package dev.lapidary.net;

import dev.lapidary.ai.AiPlayer;
import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.Action.TakeGems;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Gem;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.Turn;
import dev.lapidary.core.TurnCodec;
import dev.lapidary.duel.DuelAi;
import dev.lapidary.duel.DuelMove;
import dev.lapidary.duel.DuelState;
import dev.lapidary.session.GameMode;
import dev.lapidary.session.GameSession;
import dev.lapidary.session.LocalSession;
import dev.lapidary.session.Rulesets;
import dev.lapidary.session.SeatKind;
import dev.lapidary.session.SessionListener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(120)
class LanGameTest {

    private final List<AutoCloseable> resources = new ArrayList<>();

    @AfterEach
    void closeAll() throws Exception {
        for (AutoCloseable r : resources.reversed()) {
            r.close();
        }
    }

    private HostServer host(String name) throws IOException {
        HostServer server = new HostServer(name, 0, 0, Duration.ZERO);
        resources.add(server);
        return server;
    }

    /** Records lobby events and plays its own turns with a computer brain once started. */
    private static final class TestClient implements NetworkClient.Listener {
        final CompletableFuture<Integer> welcomed = new CompletableFuture<>();
        final CompletableFuture<String> rejected = new CompletableFuture<>();
        final CompletableFuture<ClientSession<GameState, Turn>> started = new CompletableFuture<>();
        final CountDownLatch gameOver = new CountDownLatch(1);
        final List<String> chat = new CopyOnWriteArrayList<>();
        final List<String> denials = new CopyOnWriteArrayList<>();
        final CompletableFuture<String> disconnected = new CompletableFuture<>();
        volatile boolean autoPlay = true;
        volatile GameMode mode;
        private final AiPlayer brain = new AiPlayer(Difficulty.NORMAL, 77);

        @Override
        public void welcomed(int seat) {
            welcomed.complete(seat);
        }

        @Override
        public void lobbyChanged(GameMode mode, List<NetworkClient.LobbyEntry> entries) {
            this.mode = mode;
        }

        @Override
        public void rejected(String reason) {
            rejected.complete(reason);
        }

        @Override
        public void started(ClientSession<?, ?> untyped) {
            ClientSession<GameState, Turn> session = classic(untyped);
            session.addListener(new SessionListener<GameState, Turn>() {
                @Override
                public void turnPlayed(GameState before, Turn turn, GameState after, List<String> log) {
                    if (after.isGameOver()) {
                        gameOver.countDown();
                    } else {
                        maybePlay(session);
                    }
                }

                @Override
                public void turnRejected(String reason) {
                    denials.add(reason);
                }

                @Override
                public void message(String from, String text) {
                    chat.add(from + ": " + text);
                }

                @Override
                public void disconnected(String reason) {
                    disconnected.complete(reason);
                }
            });
            started.complete(session);
            maybePlay(session);
        }

        void maybePlay(ClientSession<GameState, Turn> session) {
            if (autoPlay && session.awaitingLocalTurn()) {
                session.submit(brain.chooseTurn(session.state()));
            }
        }

        @Override
        public void chat(String from, String text) {
            chat.add(from + ": " + text);
        }

        @Override
        public void disconnected(String reason) {
            disconnected.complete(reason);
        }
    }

    /** Makes the host's own seat play automatically. */
    private static void autoPlayHost(LocalSession<?, ?> untyped, CountDownLatch over) {
        LocalSession<GameState, Turn> session = classic(untyped);
        AiPlayer brain = new AiPlayer(Difficulty.NORMAL, 5);
        session.addListener(new SessionListener<GameState, Turn>() {
            @Override
            public void turnPlayed(GameState before, Turn turn, GameState after, List<String> log) {
                if (after.isGameOver()) {
                    over.countDown();
                } else if (after.currentPlayer() == 0) {
                    Thread.ofVirtual().start(() -> session.submit(brain.chooseTurn(session.state())));
                }
            }
        });
        if (session.awaitingLocalTurn()) {
            session.submit(brain.chooseTurn(session.state()));
        }
    }

    @SuppressWarnings("unchecked")
    private static ClientSession<GameState, Turn> classic(ClientSession<?, ?> session) {
        assertEquals(GameMode.Family.CLASSIC, session.ruleset().mode().family());
        return (ClientSession<GameState, Turn>) session;
    }

    @SuppressWarnings("unchecked")
    private static LocalSession<GameState, Turn> classic(LocalSession<?, ?> session) {
        assertEquals(GameMode.Family.CLASSIC, session.ruleset().mode().family());
        return (LocalSession<GameState, Turn>) session;
    }

    private NetworkClient join(HostServer server, String name, TestClient listener) throws IOException {
        NetworkClient client = NetworkClient.connect("127.0.0.1", server.port(), name, listener);
        resources.add(client);
        return client;
    }

    private static void awaitTrue(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("condition not reached");
            }
            Thread.sleep(10);
        }
    }

    @Test
    void hostClientAndComputerPlayAWholeGameInSync() throws Exception {
        HostServer server = host("Hosty");
        server.setSeatCount(3);
        server.configureSeat(2, HostServer.SlotKind.AI, Difficulty.EASY);
        assertFalse(server.canStart());

        TestClient alice = new TestClient();
        join(server, "Alice", alice);
        assertEquals(1, alice.welcomed.get(5, TimeUnit.SECONDS));
        awaitTrue(server::canStart);

        LocalSession<GameState, Turn> session = classic(server.startGame());
        resources.add(session);
        CountDownLatch hostOver = new CountDownLatch(1);
        autoPlayHost(session, hostOver);

        ClientSession<GameState, Turn> mirror = alice.started.get(5, TimeUnit.SECONDS);
        assertEquals(1, mirror.mySeat());
        assertEquals(List.of(SeatKind.REMOTE, SeatKind.LOCAL_HUMAN, SeatKind.AI),
                mirror.seats().stream().map(s -> s.kind()).toList());
        assertEquals(Difficulty.EASY, mirror.seats().get(2).difficulty(), "the joiner sees the computer's difficulty");

        assertTrue(hostOver.await(60, TimeUnit.SECONDS));
        assertTrue(alice.gameOver.await(10, TimeUnit.SECONDS));
        GameState hostState = session.state();
        GameState clientState = mirror.state();
        assertEquals(hostState.turnsPlayed(), clientState.turnsPlayed());
        assertEquals(hostState.bank(), clientState.bank());
        assertEquals(hostState.players(), clientState.players());
        assertEquals(hostState.winners(), clientState.winners());
        assertTrue(alice.denials.isEmpty());
    }

    /** Plays one duel seat with a computer brain, move by move, on any kind of session. */
    private static void autoPlayDuel(GameSession<DuelState, DuelMove> session, long seed, CountDownLatch over,
                                     List<String> denials) {
        DuelAi brain = new DuelAi(Difficulty.NORMAL, seed);
        Runnable step = () -> Thread.ofVirtual().start(() -> {
            synchronized (brain) {
                if (session.awaitingLocalTurn()) {
                    session.submit(brain.choose(session.state()));
                }
            }
        });
        session.addListener(new SessionListener<DuelState, DuelMove>() {
            @Override
            public void turnPlayed(DuelState before, DuelMove move, DuelState after, List<String> log) {
                if (after.isGameOver()) {
                    over.countDown();
                } else {
                    step.run();
                }
            }

            @Override
            public void turnRejected(String reason) {
                denials.add(reason);
            }
        });
        step.run();
    }

    @Test
    void aDuelWithCounterfeitersStaysInSyncOverTheNetwork() throws Exception {
        HostServer server = host("Hosty");
        server.setSeatCount(3);
        server.setMode(GameMode.duel(true));
        assertEquals(2, server.slots().size(), "a duel has two seats");

        CompletableFuture<GameSession<DuelState, DuelMove>> started = new CompletableFuture<>();
        CompletableFuture<GameMode> lobbyMode = new CompletableFuture<>();
        NetworkClient.Listener listener = new NetworkClient.Listener() {
            @Override
            public void welcomed(int seat) {
            }

            @Override
            public void lobbyChanged(GameMode mode, List<NetworkClient.LobbyEntry> entries) {
                lobbyMode.complete(mode);
            }

            @Override
            public void rejected(String reason) {
            }

            @Override
            public void started(ClientSession<?, ?> session) {
                started.complete(Rulesets.duel(session));
            }

            @Override
            public void chat(String from, String text) {
            }

            @Override
            public void disconnected(String reason) {
            }
        };
        resources.add(NetworkClient.connect("127.0.0.1", server.port(), "Alice", listener));
        assertEquals(GameMode.duel(true), lobbyMode.get(5, TimeUnit.SECONDS));
        awaitTrue(server::canStart);

        CountDownLatch hostOver = new CountDownLatch(1);
        CountDownLatch clientOver = new CountDownLatch(1);
        List<String> denials = new CopyOnWriteArrayList<>();
        List<GameSession<DuelState, DuelMove>> hostSession = new ArrayList<>();
        LocalSession<?, ?> local = server.startGame(s -> hostSession.add(Rulesets.duel(s)));
        resources.add(local);
        GameSession<DuelState, DuelMove> mirror = started.get(5, TimeUnit.SECONDS);
        autoPlayDuel(mirror, 11, clientOver, denials);
        autoPlayDuel(hostSession.getFirst(), 7, hostOver, denials);

        assertTrue(hostOver.await(90, TimeUnit.SECONDS), "the duel should finish");
        assertTrue(clientOver.await(10, TimeUnit.SECONDS));
        DuelState hostState = hostSession.getFirst().state();
        DuelState clientState = mirror.state();
        assertEquals(hostState.moves(), clientState.moves());
        assertEquals(hostState.players(), clientState.players());
        assertEquals(hostState.board(), clientState.board());
        assertEquals(hostState.bag(), clientState.bag());
        assertEquals(hostState.winner(), clientState.winner());
        assertTrue(hostState.counterfeiters());
        assertTrue(denials.isEmpty(), () -> "denied: " + denials);
    }

    @Test
    void illegalTurnsFromTheNetworkAreDenied() throws Exception {
        HostServer server = host("Hosty");
        TestClient bob = new TestClient();
        bob.autoPlay = false;
        NetworkClient client = join(server, "Bob", bob);
        bob.welcomed.get(5, TimeUnit.SECONDS);
        awaitTrue(server::canStart);
        LocalSession<GameState, Turn> session = classic(server.startGame());
        resources.add(session);
        ClientSession<GameState, Turn> mirror = bob.started.get(5, TimeUnit.SECONDS);

        // Not Bob's turn yet: the client refuses locally...
        mirror.submit(Turn.of(new TakeGems(TokenSet.of(1, 1, 1))));
        assertEquals(List.of("It is not your turn."), bob.denials);
        // ...and the host refuses a turn sent anyway.
        client.send(Protocol.line(Protocol.TURN, TurnCodec.encode(Turn.of(new TakeGems(TokenSet.of(1, 1, 1))))));
        awaitTrue(() -> bob.denials.size() == 2);
        assertEquals("It is not your turn.", bob.denials.get(1));
        assertEquals(0, session.state().turnsPlayed());

        session.submit(Turn.of(new TakeGems(TokenSet.of(1, 1, 1))));
        awaitTrue(mirror::awaitingLocalTurn);
        mirror.submit(Turn.of(new TakeGems(TokenSet.of(Gem.RED, 2))));
        awaitTrue(() -> mirror.state().turnsPlayed() == 2);
        assertEquals(session.state().players(), mirror.state().players());
    }

    @Test
    void chatReachesEveryone() throws Exception {
        HostServer server = host("Hosty");
        List<String> hostChat = new CopyOnWriteArrayList<>();
        server.addLobbyListener(new HostServer.LobbyListener() {
            @Override
            public void lobbyChanged(List<HostServer.Slot> slots) {
            }

            @Override
            public void chat(String from, String text) {
                hostChat.add(from + ": " + text);
            }
        });
        TestClient carol = new TestClient();
        NetworkClient client = join(server, "Carol", carol);
        carol.welcomed.get(5, TimeUnit.SECONDS);
        client.sendChat("hello there");
        awaitTrue(() -> hostChat.contains("Carol: hello there"));
        awaitTrue(() -> carol.chat.contains("Carol: hello there"));
        server.sendLobbyChat("welcome!");
        awaitTrue(() -> carol.chat.contains("Hosty: welcome!"));
    }

    @Test
    void fullGamesAndWrongVersionsAreRejected() throws Exception {
        HostServer server = host("Hosty");
        TestClient first = new TestClient();
        join(server, "First", first);
        first.welcomed.get(5, TimeUnit.SECONDS);

        TestClient second = new TestClient();
        join(server, "Second", second);
        assertEquals("The game is full.", second.rejected.get(5, TimeUnit.SECONDS));

        try (Socket raw = new Socket("127.0.0.1", server.port());
             Writer out = new OutputStreamWriter(raw.getOutputStream(), StandardCharsets.UTF_8);
             BufferedReader in = new BufferedReader(new InputStreamReader(raw.getInputStream(), StandardCharsets.UTF_8))) {
            out.write("HELLO OTHER-9 Eve\n");
            out.flush();
            String reply = in.readLine();
            assertNotNull(reply);
            assertTrue(reply.startsWith("REJECT "), reply);
        }
    }

    @Test
    void duplicateNamesAreMadeUnique() throws Exception {
        HostServer server = host("Sam");
        TestClient sam = new TestClient();
        join(server, "Sam", sam);
        sam.welcomed.get(5, TimeUnit.SECONDS);
        awaitTrue(() -> server.slots().get(1).name().equals("Sam 2"));
    }

    @Test
    void aPlayerLeavingTheLobbyFreesTheSeat() throws Exception {
        HostServer server = host("Hosty");
        TestClient dan = new TestClient();
        NetworkClient client = join(server, "Dan", dan);
        dan.welcomed.get(5, TimeUnit.SECONDS);
        awaitTrue(server::canStart);
        client.close();
        awaitTrue(() -> server.slots().get(1).kind() == HostServer.SlotKind.OPEN);
        assertFalse(server.canStart());
    }

    @Test
    void aPlayerLeavingMidGameIsReplacedByTheComputer() throws Exception {
        HostServer server = host("Hosty");
        TestClient erin = new TestClient();
        erin.autoPlay = false;
        NetworkClient client = join(server, "Erin", erin);
        erin.welcomed.get(5, TimeUnit.SECONDS);
        awaitTrue(server::canStart);
        LocalSession<GameState, Turn> session = classic(server.startGame());
        resources.add(session);
        erin.started.get(5, TimeUnit.SECONDS);
        CountDownLatch over = new CountDownLatch(1);
        autoPlayHost(session, over);

        client.close();
        awaitTrue(() -> session.seats().get(1).kind() == SeatKind.AI);
        assertTrue(over.await(60, TimeUnit.SECONDS), "the computer finishes the game");
    }

    @Test
    void clientsAreToldWhenTheHostCloses() throws Exception {
        HostServer server = host("Hosty");
        TestClient fay = new TestClient();
        fay.autoPlay = false;
        join(server, "Fay", fay);
        fay.welcomed.get(5, TimeUnit.SECONDS);
        awaitTrue(server::canStart);
        LocalSession<GameState, Turn> session = classic(server.startGame());
        resources.add(session);
        fay.started.get(5, TimeUnit.SECONDS);
        server.close();
        assertEquals("The host closed the game.", fay.disconnected.get(5, TimeUnit.SECONDS));
    }

    @Test
    void discoveryFindsTheHost() throws Exception {
        int discoveryPort = 47_900 + (int) (ProcessHandle.current().pid() % 90);
        HostServer server = new HostServer("Finder", 0, discoveryPort, Duration.ZERO);
        resources.add(server);
        BlockingQueue<LanDiscovery.HostInfo> found = new LinkedBlockingQueue<>(
                LanDiscovery.discover(discoveryPort, Duration.ofMillis(800)));
        LanDiscovery.HostInfo info = found.stream().filter(h -> h.port() == server.port()).findFirst().orElseThrow();
        assertEquals("Finder", info.hostName());
        assertEquals(1, info.openSeats());
    }
}
