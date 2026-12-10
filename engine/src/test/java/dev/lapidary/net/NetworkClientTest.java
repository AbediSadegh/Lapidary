package dev.lapidary.net;

import dev.lapidary.core.Action.TakeGems;
import dev.lapidary.core.GameState;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.Turn;
import dev.lapidary.session.GameMode;
import dev.lapidary.session.Seat;
import dev.lapidary.session.SeatKind;
import dev.lapidary.session.SessionListener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The client against a host that the test scripts line by line. */
@Timeout(30)
class NetworkClientTest {

    private static final String ADA = Protocol.encodeTurn(Turn.of(new TakeGems(TokenSet.of(1, 1, 1))));
    private static final String BO = Protocol.encodeTurn(Turn.of(new TakeGems(TokenSet.of(0, 1, 1, 1))));

    private ServerSocket host;
    private Socket socket;
    private PrintWriter out;
    private BufferedReader in;

    /** Records what the client reports. */
    private static class Recorder implements NetworkClient.Listener {
        final CompletableFuture<ClientSession<?, ?>> started = new CompletableFuture<>();
        final CompletableFuture<String> disconnected = new CompletableFuture<>();
        final AtomicInteger startedCalls = new AtomicInteger();
        volatile Object stateWhenStarted;
        final BlockingQueue<List<Seat>> seatChanges = new LinkedBlockingQueue<>();

        @Override
        public void welcomed(int seat) {
        }

        @Override
        public void lobbyChanged(GameMode mode, List<NetworkClient.LobbyEntry> entries) {
        }

        @Override
        public void rejected(String reason) {
        }

        @Override
        public void started(ClientSession<?, ?> session) {
            startedCalls.incrementAndGet();
            stateWhenStarted = session.state();
            watchSeats(session);
            started.complete(session);
        }

        private <S, M> void watchSeats(ClientSession<S, M> session) {
            session.addListener(new SessionListener<S, M>() {
                @Override
                public void seatsChanged(List<Seat> seats) {
                    seatChanges.add(seats);
                }
            });
        }

        @Override
        public void chat(String from, String text) {
        }

        @Override
        public void disconnected(String reason) {
            disconnected.complete(reason);
        }
    }

    @BeforeEach
    void listen() throws IOException {
        host = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
    }

    @AfterEach
    void stop() throws IOException {
        if (socket != null) {
            socket.close();
        }
        host.close();
    }

    /** Connects a client and accepts it; returns its first line. */
    private NetworkClient connect(Recorder recorder) throws IOException {
        NetworkClient client = NetworkClient.connect("localhost", host.getLocalPort(), "Bo", recorder);
        socket = host.accept();
        out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
        in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        assertTrue(in.readLine().startsWith(Protocol.HELLO + " "));
        return client;
    }

    @Test
    void aResumedGameIsBroughtUpToDateBeforeItIsHandedOver() throws Exception {
        Recorder recorder = new Recorder();
        try (NetworkClient client = connect(recorder)) {
            out.println(Protocol.line(Protocol.RESUME, 2, 7, 1, GameMode.CLASSIC.encode(), "Ada:HUMAN Bo:HUMAN"));
            out.println(Protocol.line(Protocol.TURN, 0, ADA));
            out.println(Protocol.line(Protocol.TURN, 1, BO));
            ClientSession<?, ?> session = recorder.started.get(10, TimeUnit.SECONDS);
            assertEquals(2, ((GameState) recorder.stateWhenStarted).turnsPlayed(),
                    "the moves so far are replayed first, so the screen does not play them out again");
            assertEquals(1, recorder.startedCalls.get());
            assertEquals(1, session.mySeat());
            assertEquals(1, client.seat());
            assertEquals(List.of(SeatKind.REMOTE, SeatKind.LOCAL_HUMAN), session.seats().stream().map(Seat::kind).toList());
            assertEquals(Optional.empty(), session.rejoinToken(), "this host gave no token");

            out.println(Protocol.line(Protocol.REPLACED, 0));
            assertEquals(SeatKind.AI, recorder.seatChanges.poll(10, TimeUnit.SECONDS).getFirst().kind());
            out.println(Protocol.line(Protocol.RETURNED, 0));
            assertEquals(SeatKind.REMOTE, recorder.seatChanges.poll(10, TimeUnit.SECONDS).getFirst().kind(),
                    "Ada is back");
            out.println(Protocol.line(Protocol.RETURNED, 1));
            assertEquals(SeatKind.LOCAL_HUMAN, recorder.seatChanges.poll(10, TimeUnit.SECONDS).get(1).kind(),
                    "this player's own seat stays theirs");
        }
    }

    @Test
    void aResumedGameWithNoMovesYetStartsAtOnce() throws Exception {
        Recorder recorder = new Recorder();
        try (NetworkClient client = connect(recorder)) {
            out.println(Protocol.line(Protocol.RESUME, 0, 7, 0, GameMode.CLASSIC.encode(), "Ada:HUMAN Bo:AI-EASY"));
            ClientSession<?, ?> session = recorder.started.get(10, TimeUnit.SECONDS);
            assertEquals(0, client.seat());
            assertEquals(0, ((GameState) session.state()).turnsPlayed());
            assertEquals(List.of(SeatKind.LOCAL_HUMAN, SeatKind.AI), session.seats().stream().map(Seat::kind).toList());
        }
    }

    @Test
    void losingTheConnectionWhileCatchingUpIsReported() throws Exception {
        Recorder recorder = new Recorder();
        try (NetworkClient client = connect(recorder)) {
            out.println(Protocol.line(Protocol.RESUME, 3, 7, 1, GameMode.CLASSIC.encode(), "Ada:HUMAN Bo:HUMAN"));
            out.println(Protocol.line(Protocol.TURN, 0, ADA));
            socket.close();
            assertFalse(recorder.disconnected.get(10, TimeUnit.SECONDS).isBlank());
            assertFalse(recorder.started.isDone(), "a game that never caught up is not shown");
            assertEquals(1, client.seat());
        }
    }

    @Test
    void anOnlineServersTokenIsKeptForRejoining() throws Exception {
        Recorder recorder = new Recorder();
        try (NetworkClient client = connect(recorder)) {
            assertEquals(Optional.empty(), client.rejoinToken());
            String token = "s3cr3t-T0ken_abcdefghij";
            out.println(Protocol.line(Protocol.WELCOME, 1, token));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (client.rejoinToken().isEmpty() && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertEquals(Optional.of(token), client.rejoinToken());
        }
    }

    @Test
    void onlyATokenAServerGivesCanBeUsedToRejoin() {
        HttpClient http = HttpClient.newHttpClient();
        URI game = URI.create("ws://localhost:1/play/ABC234");
        for (String token : new String[] {"", "short", "has spaces in it, too many", "x".repeat(65), "a/b+c=d0123456789"}) {
            assertThrows(IllegalArgumentException.class, () -> NetworkClient.rejoin(http, game, token, new Recorder()),
                    token);
        }
    }

    @Test
    void commentaryReachesTheGameButNotTheLobby() throws Exception {
        java.util.concurrent.BlockingQueue<String> heard = new LinkedBlockingQueue<>();
        Recorder recorder = new Recorder() {
            @Override
            public void started(ClientSession<?, ?> session) {
                listen(session);
                super.started(session);
            }

            private <S, M> void listen(ClientSession<S, M> session) {
                session.addListener(new SessionListener<S, M>() {
                    @Override
                    public void commented(String text) {
                        heard.add(text);
                    }
                });
            }
        };
        try (NetworkClient client = connect(recorder)) {
            out.println(Protocol.line(Protocol.COMMENT, Protocol.encodeText("Too early: no game yet")));
            out.println(Protocol.line(Protocol.START, 7, 1, GameMode.CLASSIC.encode(), "Ada:HUMAN Bo:HUMAN"));
            recorder.started.get(10, TimeUnit.SECONDS);
            out.println(Protocol.line(Protocol.COMMENT, Protocol.encodeText("Ada opens with a bold reserve!")));
            assertEquals("Ada opens with a bold reserve!", heard.poll(10, TimeUnit.SECONDS));
            assertTrue(heard.isEmpty(), "the lobby comment was dropped");
            assertEquals(1, client.seat());
        }
    }
}
