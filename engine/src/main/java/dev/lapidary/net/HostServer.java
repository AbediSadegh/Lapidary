package dev.lapidary.net;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.IllegalMoveException;
import dev.lapidary.net.Protocol.Message;
import dev.lapidary.session.GameMode;
import dev.lapidary.session.LocalSession;
import dev.lapidary.session.Ruleset;
import dev.lapidary.session.Rulesets;
import dev.lapidary.session.Seat;
import dev.lapidary.session.SessionListener;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Hosts a LAN game: runs the lobby, assigns joining players to open seats, then runs the
 * authoritative {@link LocalSession} and relays turns to every client.
 *
 * <p>Seat 0 is always the host's own player.
 */
public final class HostServer implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(HostServer.class.getName());

    /** What occupies a lobby seat. */
    public enum SlotKind { HOST, AI, OPEN, REMOTE }

    /** A lobby seat as the host UI shows it. */
    public record Slot(SlotKind kind, String name, Difficulty difficulty) {
    }

    /** Lobby events for the host UI. Called from network threads. */
    public interface LobbyListener {
        void lobbyChanged(List<Slot> slots);

        default void chat(String from, String text) {
        }
    }

    private final String hostName;
    private final ServerSocket serverSocket;
    private final AutoCloseable discovery;
    private final Duration aiDelay;
    private final List<LobbyListener> lobbyListeners = new CopyOnWriteArrayList<>();
    /** Connections that have joined, by seat. Read without the lock by the broadcaster. */
    private final Map<Integer, Connection> seatConnections = new ConcurrentHashMap<>();
    private final List<SlotState> slots = new ArrayList<>();

    private GameMode mode = GameMode.CLASSIC;
    private LocalSession<?, ?> session;
    private boolean closed;

    private static final class SlotState {
        SlotKind kind;
        String name;
        Difficulty difficulty;
        Connection connection;

        SlotState(SlotKind kind, String name, Difficulty difficulty) {
            this.kind = kind;
            this.name = name;
            this.difficulty = difficulty;
        }
    }

    /**
     * Opens the server socket and starts accepting players.
     *
     * @param port TCP port, or 0 to pick a free one
     */
    public HostServer(String hostName, int port, int discoveryPort, Duration aiDelay) throws IOException {
        this.hostName = Objects.requireNonNull(hostName);
        this.aiDelay = Objects.requireNonNull(aiDelay);
        this.slots.add(new SlotState(SlotKind.HOST, hostName, Difficulty.NORMAL));
        this.slots.add(new SlotState(SlotKind.OPEN, "", Difficulty.NORMAL));
        this.serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new InetSocketAddress(port));
        this.discovery = discoveryPort > 0
                ? LanDiscovery.respond(discoveryPort, serverSocket.getLocalPort(), this::advertisement)
                : () -> { };
        Thread.ofVirtual().name("lapidary-accept").start(this::acceptLoop);
    }

    public int port() {
        return serverSocket.getLocalPort();
    }

    public void addLobbyListener(LobbyListener listener) {
        lobbyListeners.add(listener);
        listener.lobbyChanged(slots());
    }

    public synchronized List<Slot> slots() {
        return slots.stream().map(s -> new Slot(s.kind, s.name, s.difficulty)).toList();
    }

    public synchronized GameMode mode() {
        return mode;
    }

    /** Chooses the game; a duel has exactly two seats, so extra seats are removed. */
    public synchronized void setMode(GameMode newMode) {
        requireLobby();
        this.mode = Objects.requireNonNull(newMode);
        if (slots.size() > newMode.maxPlayers()) {
            setSeatCount(newMode.maxPlayers());
        } else {
            lobbyChanged();
        }
    }

    /** Sets the number of seats; seats added are open, removed players are sent away. */
    public synchronized void setSeatCount(int count) {
        if (count < mode.minPlayers() || count > mode.maxPlayers()) {
            throw new IllegalArgumentException("Seat count must be " + mode.minPlayers() + ".." + mode.maxPlayers());
        }
        requireLobby();
        while (slots.size() > count) {
            SlotState removed = slots.removeLast();
            kick(slots.size(), removed, "The host removed your seat.");
        }
        while (slots.size() < count) {
            slots.add(new SlotState(SlotKind.OPEN, "", Difficulty.NORMAL));
        }
        lobbyChanged();
    }

    /** Makes a seat (1..n-1) open for a network player, or a computer player. */
    public synchronized void configureSeat(int index, SlotKind kind, Difficulty difficulty) {
        requireLobby();
        if (index <= 0 || index >= slots.size()) {
            throw new IllegalArgumentException("Seat " + index + " cannot be changed");
        }
        if (kind != SlotKind.OPEN && kind != SlotKind.AI) {
            throw new IllegalArgumentException("A seat can only be made open or AI");
        }
        SlotState slot = slots.get(index);
        if (slot.kind == SlotKind.REMOTE && kind == SlotKind.OPEN) {
            return; // already holds a network player
        }
        if (slot.kind == SlotKind.REMOTE) {
            kick(index, slot, "The host gave your seat to a computer player.");
        }
        slot.kind = kind;
        slot.difficulty = difficulty;
        slot.name = kind == SlotKind.AI ? aiName(index) : "";
        slot.connection = null;
        lobbyChanged();
    }

    public synchronized boolean canStart() {
        return session == null && slots.stream().noneMatch(s -> s.kind == SlotKind.OPEN);
    }

    /** Deals the game and tells every client. The returned session belongs to the caller. */
    public LocalSession<?, ?> startGame() {
        return startGame(session -> { });
    }

    /**
     * Deals the game and tells every client. The session starts under the host's lock, after START
     * is queued, so a client's first move waits for it rather than reaching a session that has not
     * started; the session's listeners must not call back into the host.
     *
     * @param beforeStart runs before any turn can be played, to register listeners
     */
    public LocalSession<?, ?> startGame(Consumer<LocalSession<?, ?>> beforeStart) {
        LocalSession<?, ?> started;
        synchronized (this) {
            if (!canStart()) {
                throw new IllegalStateException("Every seat must be filled before starting");
            }
            List<Seat> seats = new ArrayList<>();
            for (SlotState slot : slots) {
                seats.add(switch (slot.kind) {
                    case HOST -> Seat.human(slot.name);
                    case AI -> Seat.ai(slot.name, slot.difficulty);
                    case REMOTE -> Seat.remote(slot.name);
                    case OPEN -> throw new IllegalStateException("open seat");
                });
            }
            long seed = new SecureRandom().nextLong();
            started = create(Rulesets.of(mode), seats, seed);
            session = started;
            List<String> names = new ArrayList<>();
            for (SlotState slot : slots) {
                names.add(Protocol.encodeText(slot.name) + ":"
                        + Protocol.seatKind(slot.kind == SlotKind.AI ? slot.difficulty : null));
            }
            for (int i = 0; i < slots.size(); i++) {
                Connection connection = slots.get(i).connection;
                if (connection != null) {
                    connection.send(Protocol.line(Protocol.START, seed, i, mode.encode(), String.join(" ", names)));
                }
            }
            beforeStart.accept(started);
            started.start();
        }
        return started;
    }

    /** Sends a lobby chat line from the host. In a running game use the session instead. */
    public void sendLobbyChat(String text) {
        relayLobbyChat(hostName, text);
    }

    @Override
    public void close() {
        List<Connection> connections;
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            connections = new ArrayList<>(seatConnections.values());
            seatConnections.clear();
        }
        for (Connection c : connections) {
            c.send(Protocol.line(Protocol.END, Protocol.encodeText("The host closed the game.")));
            c.closeAfterSending("Host closed.");
        }
        try {
            discovery.close();
        } catch (Exception e) {
            LOG.log(Level.FINE, "Closing discovery", e);
        }
        try {
            serverSocket.close();
        } catch (IOException e) {
            LOG.log(Level.FINE, "Closing server socket", e);
        }
    }

    // ---------------------------------------------------------------- networking

    private void acceptLoop() {
        while (!serverSocket.isClosed()) {
            try {
                Socket socket = serverSocket.accept();
                new SocketConnection(socket, new ClientHandler()).start();
            } catch (IOException e) {
                if (!serverSocket.isClosed()) {
                    LOG.log(Level.WARNING, "Accept failed", e);
                }
            }
        }
    }

    /** Handles one client. Its methods run on that client's reader thread. */
    private final class ClientHandler implements Connection.Handler {
        private int seat = -1;
        private String name = "";

        @Override
        public void lineReceived(Connection connection, String line) {
            Message message = Message.parse(line);
            if (seat < 0) {
                if (!message.command().equals(Protocol.HELLO)) {
                    throw new ProtocolException("Expected HELLO");
                }
                join(connection, message);
                return;
            }
            switch (message.command()) {
                case Protocol.TURN -> playTurn(connection, message);
                case Protocol.CHAT -> chat(message);
                default -> throw new ProtocolException("Unexpected " + message.command());
            }
        }

        private void join(Connection connection, Message message) {
            if (!Protocol.VERSION.equals(message.field(0))) {
                rejectAndClose(connection, "This host runs " + Protocol.VERSION + ".");
                return;
            }
            String requested = Protocol.decodeText(message.field(1)).strip();
            synchronized (HostServer.this) {
                if (closed || session != null) {
                    rejectAndClose(connection, "The game has already started.");
                    return;
                }
                int open = -1;
                for (int i = 0; i < slots.size() && open < 0; i++) {
                    if (slots.get(i).kind == SlotKind.OPEN) {
                        open = i;
                    }
                }
                if (open < 0) {
                    rejectAndClose(connection, "The game is full.");
                    return;
                }
                seat = open;
                name = uniqueName(requested.isEmpty() ? "Player " + (open + 1) : requested);
                SlotState slot = slots.get(open);
                slot.kind = SlotKind.REMOTE;
                slot.name = name;
                slot.connection = connection;
                seatConnections.put(open, connection);
                connection.send(Protocol.line(Protocol.WELCOME, open));
                lobbyChanged();
            }
            relayLobbyChat("", name + " joined.");
        }

        private void playTurn(Connection connection, Message message) {
            LocalSession<?, ?> game;
            synchronized (HostServer.this) {
                game = session;
            }
            if (game == null) {
                throw new ProtocolException("The game has not started");
            }
            try {
                submitRemote(game, seat, message.field(0));
            } catch (IllegalMoveException | ProtocolException e) {
                connection.send(Protocol.line(Protocol.DENIED, Protocol.encodeText(e.getMessage())));
            }
        }

        private void chat(Message message) {
            String text = Protocol.decodeText(message.field(0));
            LocalSession<?, ?> game;
            synchronized (HostServer.this) {
                game = session;
            }
            if (game != null) {
                game.postMessage(name, text);
            } else {
                relayLobbyChat(name, text);
            }
        }

        @Override
        public void closed(Connection connection, String reason) {
            LocalSession<?, ?> game;
            synchronized (HostServer.this) {
                if (seat < 0 || closed || slots.size() <= seat || slots.get(seat).connection != connection) {
                    return; // never joined, kicked, or the host is shutting down
                }
                seatConnections.remove(seat);
                game = session;
                SlotState slot = slots.get(seat);
                slot.connection = null;
                if (game == null) {
                    slot.kind = SlotKind.OPEN;
                    slot.name = "";
                    lobbyChanged();
                } else {
                    slot.kind = SlotKind.AI;
                }
            }
            if (game == null) {
                relayLobbyChat("", name + " left.");
            } else if (!isOver(game)) {
                broadcast(Protocol.line(Protocol.REPLACED, seat));
                game.replaceWithAi(seat, Difficulty.NORMAL);
            }
        }
    }

    private <S, M> LocalSession<S, M> create(Ruleset<S, M> ruleset, List<Seat> seats, long seed) {
        LocalSession<S, M> created = new LocalSession<>(ruleset, seats, seed, aiDelay);
        created.addListener(new Broadcaster<>(ruleset));
        return created;
    }

    private static <S, M> void submitRemote(LocalSession<S, M> game, int seat, String text) {
        M move;
        try {
            move = game.ruleset().decode(text);
        } catch (IllegalArgumentException e) {
            throw new ProtocolException("Malformed move: " + text);
        }
        game.submitRemote(seat, move);
    }

    private static <S, M> boolean isOver(LocalSession<S, M> game) {
        return game.ruleset().isGameOver(game.state());
    }

    /** Relays everything the authoritative session does to the clients. */
    private final class Broadcaster<S, M> implements SessionListener<S, M> {
        private final Ruleset<S, M> ruleset;

        Broadcaster(Ruleset<S, M> ruleset) {
            this.ruleset = ruleset;
        }

        @Override
        public void turnPlayed(S before, M move, S after, List<String> log) {
            broadcast(Protocol.line(Protocol.TURN, ruleset.currentPlayer(before), ruleset.encode(move)));
        }

        @Override
        public void message(String from, String text) {
            broadcast(Protocol.line(Protocol.CHAT, Protocol.encodeText(from), Protocol.encodeText(text)));
        }
    }

    private void broadcast(String line) {
        seatConnections.values().forEach(c -> c.send(line));
    }

    private void relayLobbyChat(String from, String text) {
        broadcast(Protocol.line(Protocol.CHAT, Protocol.encodeText(from), Protocol.encodeText(text)));
        lobbyListeners.forEach(l -> l.chat(from, text));
    }

    private void rejectAndClose(Connection connection, String reason) {
        connection.send(Protocol.line(Protocol.REJECT, Protocol.encodeText(reason)));
        connection.closeAfterSending(reason);
    }

    private void kick(int index, SlotState slot, String reason) {
        if (slot.connection != null) {
            Connection connection = slot.connection;
            slot.connection = null;
            seatConnections.remove(index);
            rejectAndClose(connection, reason);
        }
    }

    private void lobbyChanged() {
        List<Slot> snapshot = slots();
        List<String> fields = new ArrayList<>();
        for (Slot slot : snapshot) {
            fields.add(Protocol.encodeText(slot.name()) + ":" + slot.kind().name());
        }
        broadcast(Protocol.line(Protocol.LOBBY, mode.encode(), String.join(" ", fields)));
        lobbyListeners.forEach(l -> l.lobbyChanged(snapshot));
    }

    private void requireLobby() {
        if (session != null) {
            throw new IllegalStateException("The game has already started");
        }
    }

    private synchronized LanDiscovery.Advertisement advertisement() {
        int open = session != null ? 0 : (int) slots.stream().filter(s -> s.kind == SlotKind.OPEN).count();
        return new LanDiscovery.Advertisement(hostName, open);
    }

    private String uniqueName(String requested) {
        String name = requested.length() > 20 ? requested.substring(0, 20) : requested;
        String candidate = name;
        int n = 2;
        while (true) {
            String test = candidate;
            if (slots.stream().noneMatch(s -> s.name.equalsIgnoreCase(test))) {
                return candidate;
            }
            candidate = name + " " + n++;
        }
    }

    /** Computer players are named after gems; their difficulty is shown beside the name. */
    private static String aiName(int index) {
        String[] names = {"Agate", "Beryl", "Citrine", "Jasper"};
        return names[index % names.length];
    }
}
