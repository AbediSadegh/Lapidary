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
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Joins a game hosted on the LAN or on an online server; both speak {@link Protocol}. Reports lobby
 * events to a {@link Listener} and, once the game starts, hands over to a {@link ClientSession}.
 */
public final class NetworkClient implements AutoCloseable {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    /** What an online server's rejoin token looks like: URL-safe Base64. */
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{16,64}");

    /** A lobby seat as the host describes it. */
    public record LobbyEntry(String name, String kind) {
    }

    /** Lobby events, called on the network thread. */
    public interface Listener {
        void welcomed(int seat);

        void lobbyChanged(GameMode mode, List<LobbyEntry> entries);

        void rejected(String reason);

        /**
         * The game began, or after a rejoin carries on from where it is. Register session listeners
         * before returning, so no turn is missed.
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
    private volatile String rejoinToken;
    /** Moves a rejoined game still has to replay before it is handed to the listener. */
    private volatile int catchingUp;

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
        return open(Protocol.line(Protocol.HELLO, Protocol.VERSION, Protocol.encodeText(playerName)), null, listener,
                handler -> WebSocketConnection.open(http, uri, CONNECT_TIMEOUT, handler));
    }

    /**
     * Takes back a seat in a running online game after the connection was lost, with the token the
     * server gave when the player joined. The game arrives on {@link Listener#started}, already up
     * to date; a refusal on {@link Listener#rejected}.
     *
     * @param uri the game's {@code ws:} or {@code wss:} address
     * @throws IllegalArgumentException if the token is not one a server gives
     */
    public static NetworkClient rejoin(HttpClient http, URI uri, String token, Listener listener) throws IOException {
        if (!TOKEN.matcher(token).matches()) {
            throw new IllegalArgumentException("That is not a rejoin token.");
        }
        return open(Protocol.line(Protocol.REJOIN, Protocol.VERSION, token), token, listener,
                handler -> WebSocketConnection.open(http, uri, CONNECT_TIMEOUT, handler));
    }

    private static NetworkClient join(String playerName, Listener listener, Transport transport) throws IOException {
        return open(Protocol.line(Protocol.HELLO, Protocol.VERSION, Protocol.encodeText(playerName)), null, listener,
                transport);
    }

    private static NetworkClient open(String greeting, String token, Listener listener, Transport transport)
            throws IOException {
        NetworkClient client = new NetworkClient(listener, transport);
        client.rejoinToken = token;
        client.connection.start();
        client.connection.send(greeting);
        return client;
    }

    public int seat() {
        return seat;
    }

    /**
     * The secret with which this player can take the seat back after losing the connection, once an
     * online server has given it; LAN hosts give none.
     */
    public Optional<String> rejoinToken() {
        return Optional.ofNullable(rejoinToken);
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
                    if (m.fields().size() > 1 && TOKEN.matcher(m.field(1)).matches()) {
                        rejoinToken = m.field(1);
                    }
                    listener.welcomed(seat);
                }
                case Protocol.REJECT -> {
                    rejected = true;
                    listener.rejected(Protocol.decodeText(m.field(0)));
                }
                case Protocol.LOBBY -> listener.lobbyChanged(Protocol.decodeMode(m.field(0)),
                        parseLobby(m.fields().subList(1, m.fields().size())));
                case Protocol.START -> listener.started(begin(m.fields()));
                case Protocol.RESUME -> resume(m);
                case Protocol.CHAT -> {
                    String from = Protocol.decodeText(m.field(0));
                    String text = Protocol.decodeText(m.field(1));
                    if (game != null) {
                        game.receiveChat(from, text);
                    } else {
                        listener.chat(from, text);
                    }
                }
                case Protocol.TURN -> turn(requireGame(game), m);
                case Protocol.DENIED -> requireGame(game).receiveDenied(Protocol.decodeText(m.field(0)));
                case Protocol.REPLACED -> requireGame(game).receiveReplaced(m.intField(0));
                case Protocol.RETURNED -> requireGame(game).receiveReturned(m.intField(0));
                case Protocol.COMMENT -> {
                    if (game != null) { // commentary is for the game, not the lobby
                        game.receiveComment(Protocol.decodeText(m.field(0)));
                    }
                }
                case Protocol.END -> {
                    String reason = Protocol.decodeText(m.field(0));
                    connection.closeAfterSending(reason);
                }
                default -> throw new ProtocolException("Unexpected " + m.command());
            }
        }

        /** Rejoined: the game so far follows as TURN lines, replayed before the listener sees it. */
        private void resume(Message m) {
            int moves = m.intField(0);
            if (moves < 0) {
                throw new ProtocolException("Invalid number of moves " + moves);
            }
            ClientSession<?, ?> resumed = begin(m.fields().subList(1, m.fields().size()));
            catchingUp = moves;
            if (moves == 0) {
                listener.started(resumed);
            }
        }

        private void turn(ClientSession<?, ?> game, Message m) {
            game.receiveTurn(m.intField(0), m.field(1));
            if (catchingUp > 0 && --catchingUp == 0) {
                listener.started(game);
            }
        }

        /** A game from START's fields: seed, this player's seat, mode and every seat. */
        private ClientSession<?, ?> begin(List<String> fields) {
            if (fields.size() < 4) {
                throw new ProtocolException("Missing game details");
            }
            long seed;
            int mySeat;
            try {
                seed = Long.parseLong(fields.get(0));
                mySeat = Integer.parseInt(fields.get(1));
            } catch (NumberFormatException e) {
                throw new ProtocolException("Malformed game details");
            }
            GameMode mode = Protocol.decodeMode(fields.get(2));
            List<String> names = new ArrayList<>();
            List<Difficulty> computers = new ArrayList<>();
            for (String field : fields.subList(3, fields.size())) {
                int colon = field.lastIndexOf(':');
                if (colon < 0) {
                    throw new ProtocolException("Malformed seat: " + field);
                }
                names.add(Protocol.decodeText(field.substring(0, colon)));
                computers.add(Protocol.parseSeatKind(field.substring(colon + 1)));
            }
            ClientSession<?, ?> created = create(Rulesets.of(mode), names, computers, seed, mySeat);
            seat = mySeat;
            session = created;
            return created;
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
            if (game != null && catchingUp == 0) {
                game.receiveDisconnect(reason);
            } else if (!rejected) {
                listener.disconnected(reason); // no game yet, or lost while catching up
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
