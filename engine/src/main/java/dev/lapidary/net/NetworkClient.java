package dev.lapidary.net;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.net.Protocol.Message;
import dev.lapidary.session.GameMode;
import dev.lapidary.session.Ruleset;
import dev.lapidary.session.Rulesets;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Joins a game hosted on the LAN or on an online server; both speak {@link Protocol}. Reports lobby
 * events to a {@link Listener} and, once the game starts, hands over to a {@link ClientSession}.
 */
public final class NetworkClient implements AutoCloseable {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /** A lobby seat as the host describes it. */
    public record LobbyEntry(String name, String kind) {
    }

    /** Lobby events, called on the network thread. */
    public interface Listener {
        void welcomed(int seat);

        void lobbyChanged(GameMode mode, List<LobbyEntry> entries);

        void rejected(String reason);

        /**
         * The game began. Register session listeners before returning, so no turn is missed.
         */
        void started(ClientSession<?, ?> session);

        void chat(String from, String text);

        void disconnected(String reason);
    }

    /** Opens a transport whose lines go to the given handler. */
    @FunctionalInterface
    private interface Transport {
        Connection open(Connection.Handler handler) throws IOException;
    }

    private final Listener listener;
    private final Connection connection;
    private volatile ClientSession<?, ?> session;
    private volatile int seat = -1;
    private volatile boolean rejected;

    private NetworkClient(Listener listener, Transport transport) throws IOException {
        this.listener = Objects.requireNonNull(listener);
        this.connection = transport.open(new Handler());
    }

    /** Connects to a LAN host and asks to join; answers arrive on the listener. */
    public static NetworkClient connect(String host, int port, String playerName, Listener listener)
            throws IOException {
        return join(playerName, listener, handler -> {
            Socket socket = new Socket();
            try {
                socket.connect(new InetSocketAddress(host, port), (int) CONNECT_TIMEOUT.toMillis());
                return new SocketConnection(socket, handler);
            } catch (IOException e) {
                socket.close();
                throw e;
            }
        });
    }

    /**
     * Connects to a game on an online server over a WebSocket and asks to join; answers arrive on
     * the listener.
     *
     * @param uri the game's {@code ws:} or {@code wss:} address
     */
    public static NetworkClient connect(HttpClient http, URI uri, String playerName, Listener listener)
            throws IOException {
        return join(playerName, listener, handler -> WebSocketConnection.open(http, uri, CONNECT_TIMEOUT, handler));
    }

    private static NetworkClient join(String playerName, Listener listener, Transport transport) throws IOException {
        NetworkClient client = new NetworkClient(listener, transport);
        client.connection.start();
        client.connection.send(Protocol.line(Protocol.HELLO, Protocol.VERSION, Protocol.encodeText(playerName)));
        return client;
    }

    public int seat() {
        return seat;
    }

    void send(String line) {
        connection.send(line);
    }

    public void sendChat(String text) {
        connection.send(Protocol.line(Protocol.CHAT, Protocol.encodeText(text)));
    }

    @Override
    public void close() {
        connection.closeAfterSending("You left the game.");
    }

    private final class Handler implements Connection.Handler {
        @Override
        public void lineReceived(Connection c, String line) {
            Message m = Message.parse(line);
            ClientSession<?, ?> game = session;
            switch (m.command()) {
                case Protocol.WELCOME -> {
                    seat = m.intField(0);
                    listener.welcomed(seat);
                }
                case Protocol.REJECT -> {
                    rejected = true;
                    listener.rejected(Protocol.decodeText(m.field(0)));
                }
                case Protocol.LOBBY -> listener.lobbyChanged(Protocol.decodeMode(m.field(0)),
                        parseLobby(m.fields().subList(1, m.fields().size())));
                case Protocol.START -> start(m);
                case Protocol.CHAT -> {
                    String from = Protocol.decodeText(m.field(0));
                    String text = Protocol.decodeText(m.field(1));
                    if (game != null) {
                        game.receiveChat(from, text);
                    } else {
                        listener.chat(from, text);
                    }
                }
                case Protocol.TURN -> requireGame(game).receiveTurn(m.intField(0), m.field(1));
                case Protocol.DENIED -> requireGame(game).receiveDenied(Protocol.decodeText(m.field(0)));
                case Protocol.REPLACED -> requireGame(game).receiveReplaced(m.intField(0));
                case Protocol.END -> {
                    String reason = Protocol.decodeText(m.field(0));
                    connection.closeAfterSending(reason);
                }
                default -> throw new ProtocolException("Unexpected " + m.command());
            }
        }

        private void start(Message m) {
            long seed = m.longField(0);
            int mySeat = m.intField(1);
            GameMode mode = Protocol.decodeMode(m.field(2));
            List<String> names = new ArrayList<>();
            List<Difficulty> computers = new ArrayList<>();
            for (String field : m.fields().subList(3, m.fields().size())) {
                int colon = field.lastIndexOf(':');
                if (colon < 0) {
                    throw new ProtocolException("Malformed seat: " + field);
                }
                names.add(Protocol.decodeText(field.substring(0, colon)));
                computers.add(Protocol.parseSeatKind(field.substring(colon + 1)));
            }
            ClientSession<?, ?> created = create(Rulesets.of(mode), names, computers, seed, mySeat);
            session = created;
            listener.started(created);
        }

        private <S, M> ClientSession<S, M> create(Ruleset<S, M> ruleset, List<String> names,
                                                  List<Difficulty> computers, long seed, int mySeat) {
            return new ClientSession<>(NetworkClient.this, ruleset, names, computers, seed, mySeat);
        }

        private ClientSession<?, ?> requireGame(ClientSession<?, ?> game) {
            if (game == null) {
                throw new ProtocolException("No game in progress");
            }
            return game;
        }

        @Override
        public void closed(Connection c, String reason) {
            ClientSession<?, ?> game = session;
            if (game != null) {
                game.receiveDisconnect(reason);
            } else if (!rejected) {
                listener.disconnected(reason);
            }
        }
    }

    private static List<LobbyEntry> parseLobby(List<String> fields) {
        List<LobbyEntry> entries = new ArrayList<>();
        for (String field : fields) {
            int colon = field.lastIndexOf(':');
            if (colon < 0) {
                throw new ProtocolException("Malformed lobby seat: " + field);
            }
            entries.add(new LobbyEntry(Protocol.decodeText(field.substring(0, colon)), field.substring(colon + 1)));
        }
        return List.copyOf(entries);
    }
}
