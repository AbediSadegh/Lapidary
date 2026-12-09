package dev.lapidary.server.game;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.IllegalMoveException;
import dev.lapidary.net.Protocol;
import dev.lapidary.net.Protocol.Message;
import dev.lapidary.net.ProtocolException;
import dev.lapidary.online.GameSummary;
import dev.lapidary.online.GameSummary.SeatKind;
import dev.lapidary.online.GameSummary.Status;
import dev.lapidary.online.NewGame;
import dev.lapidary.session.GameMode;
import dev.lapidary.session.LocalSession;
import dev.lapidary.session.Ruleset;
import dev.lapidary.session.Rulesets;
import dev.lapidary.session.Seat;
import dev.lapidary.session.SessionListener;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;

/**
 * One game on the server, from its lobby to its end. People join over {@link Peer}s and take the
 * open seats in order; the game starts by itself when the last one is taken. From then on it works
 * like a LAN host: the authoritative {@link LocalSession} checks every move, plays the computer
 * seats and its moves are relayed to every player.
 *
 * <p>Lines are relayed through {@link #seated}, which is read without this room's lock, because the
 * session reports moves while holding its own lock and the room calls into the session while
 * holding the room's: taking both in the other order would deadlock.
 */
public final class GameRoom {

    static final int MAX_NAME = 20;
    static final int MAX_CHAT = 300;
    private static final String[] COMPUTER_NAMES = {"Agate", "Beryl", "Citrine", "Jasper"};

    /** The limits a room enforces on its own; see {@link dev.lapidary.server.LapidaryProperties}. */
    record Timeouts(Duration join, Duration idle, Duration finished) {
    }

    private final String code;
    private final GameMode mode;
    private final String title;
    private final boolean listed;
    private final Duration computerDelay;
    private final ScheduledExecutorService computers;
    private final Clock clock;
    private final Instant created;

    private final List<Slot> slots = new ArrayList<>();
    /** The seat of every person connected. */
    private final Map<Peer, Integer> seated = new ConcurrentHashMap<>();
    private LocalSession<?, ?> session;
    private volatile Status status = Status.WAITING;
    private volatile Instant lastActivity;
    private volatile Instant finishedAt;
    private volatile boolean closed;

    private static final class Slot {
        SeatKind kind;
        String name;
        Difficulty difficulty;

        Slot(SeatKind kind, String name, Difficulty difficulty) {
            this.kind = kind;
            this.name = name;
            this.difficulty = difficulty;
        }
    }

    private GameRoom(String code, GameMode mode, String title, boolean listed, List<Slot> slots,
                     Duration computerDelay, ScheduledExecutorService computers, Clock clock) {
        this.code = code;
        this.mode = mode;
        this.title = title;
        this.listed = listed;
        this.slots.addAll(slots);
        this.computerDelay = computerDelay;
        this.computers = computers;
        this.clock = clock;
        this.created = clock.instant();
        this.lastActivity = created;
    }

    /**
     * Sets up a game from a request.
     *
     * @throws IllegalArgumentException if the request is not a game that can be played
     */
    static GameRoom create(String code, NewGame request, Duration computerDelay, ScheduledExecutorService computers,
                           Clock clock) {
        Objects.requireNonNull(request, "request");
        if (request.mode() == null || request.mode().isBlank()) {
            throw new IllegalArgumentException("Choose a game.");
        }
        GameMode mode;
        try {
            mode = GameMode.decode(request.mode());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown game: " + request.mode());
        }
        List<NewGame.Seat> seats = request.seats();
        if (seats.size() < mode.minPlayers() || seats.size() > mode.maxPlayers()) {
            throw new IllegalArgumentException(mode.minPlayers() == mode.maxPlayers()
                    ? "This game needs exactly " + mode.minPlayers() + " seats."
                    : "This game needs " + mode.minPlayers() + " to " + mode.maxPlayers() + " seats.");
        }
        if (seats.stream().allMatch(seat -> seat != null && seat.computer())) {
            throw new IllegalArgumentException("At least one seat must be for a person.");
        }
        List<Slot> slots = new ArrayList<>();
        for (int i = 0; i < seats.size(); i++) {
            NewGame.Seat seat = Objects.requireNonNull(seats.get(i), "seat");
            if (seat.computer()) {
                Difficulty difficulty = seat.difficulty() == null ? Difficulty.NORMAL : seat.difficulty();
                slots.add(new Slot(SeatKind.COMPUTER, computerName(i), difficulty));
            } else {
                slots.add(new Slot(SeatKind.OPEN, "", Difficulty.NORMAL));
            }
        }
        String host = cleanName(request.host());
        String title = host.isEmpty() ? "Game " + code : host + "'s game";
        return new GameRoom(code, mode, title, request.listed(), slots, computerDelay, computers, clock);
    }

    public String code() {
        return code;
    }

    public boolean listed() {
        return listed;
    }

    public Instant created() {
        return created;
    }

    public Status status() {
        return status;
    }

    public boolean isClosed() {
        return closed;
    }

    /** People connected to the game now. */
    public int people() {
        return seated.size();
    }

    public synchronized GameSummary summary() {
        List<GameSummary.Seat> seats = slots.stream()
                .map(slot -> new GameSummary.Seat(slot.kind == SeatKind.OPEN ? "" : slot.name, slot.kind))
                .toList();
        return new GameSummary(code, title, mode.encode(), status, seats, listed);
    }

    // ------------------------------------------------------------------ messages from players

    /**
     * Handles one line from a connection: {@code HELLO} to join, then {@code TURN} and {@code CHAT}.
     *
     * @throws ProtocolException if the line breaks the protocol; drop the connection
     */
    public void received(Peer peer, String line) {
        Message message = Message.parse(line);
        lastActivity = clock.instant();
        Integer seat = seated.get(peer);
        if (seat == null) {
            if (!message.command().equals(Protocol.HELLO)) {
                throw new ProtocolException("Expected HELLO");
            }
            join(peer, message);
            return;
        }
        switch (message.command()) {
            case Protocol.TURN -> playTurn(peer, seat, message);
            case Protocol.CHAT -> chat(seat, message);
            default -> throw new ProtocolException("Unexpected " + message.command());
        }
    }

    /** A connection closed: frees the seat in the lobby, or hands it to a computer mid-game. */
    public void left(Peer peer) {
        Integer seat = seated.remove(peer);
        if (seat == null) {
            return;
        }
        String name;
        LocalSession<?, ?> game;
        boolean nobodyLeft;
        synchronized (this) {
            Slot slot = slots.get(seat);
            name = slot.name;
            game = session;
            nobodyLeft = seated.isEmpty();
            if (game == null) {
                slot.kind = SeatKind.OPEN;
                slot.name = "";
                broadcastLobby();
            } else if (status == Status.PLAYING) {
                slot.kind = SeatKind.COMPUTER;
                slot.difficulty = Difficulty.NORMAL;
            }
        }
        if (nobodyLeft && status != Status.FINISHED) {
            close("Everyone left.");
        } else if (game == null) {
            broadcastChat("", name + " left.");
        } else if (status == Status.PLAYING) {
            broadcast(Protocol.line(Protocol.REPLACED, seat));
            game.replaceWithAi(seat, Difficulty.NORMAL);
        }
    }

    private void join(Peer peer, Message hello) {
        if (!Protocol.VERSION.equals(hello.field(0))) {
            reject(peer, "This server runs " + Protocol.VERSION + "; update Lapidary to play here.");
            return;
        }
        String requested = cleanName(Protocol.decodeText(hello.field(1)));
        String name;
        boolean full;
        synchronized (this) {
            if (closed || session != null) {
                reject(peer, "The game has already started.");
                return;
            }
            int open = firstOpenSeat();
            if (open < 0) {
                reject(peer, "The game is full.");
                return;
            }
            name = uniqueName(requested.isEmpty() ? "Player " + (open + 1) : requested);
            Slot slot = slots.get(open);
            slot.kind = SeatKind.PERSON;
            slot.name = name;
            seated.put(peer, open);
            peer.send(Protocol.line(Protocol.WELCOME, open));
            broadcastLobby();
            full = firstOpenSeat() < 0;
        }
        broadcastChat("", name + " joined.");
        if (full) {
            start();
        }
    }

    private void playTurn(Peer peer, int seat, Message message) {
        LocalSession<?, ?> game;
        synchronized (this) {
            game = session;
        }
        if (game == null) {
            throw new ProtocolException("The game has not started");
        }
        try {
            submit(game, seat, message.field(0));
        } catch (IllegalMoveException | ProtocolException e) {
            peer.send(Protocol.line(Protocol.DENIED, Protocol.encodeText(e.getMessage())));
        }
    }

    private void chat(int seat, Message message) {
        String text = Protocol.decodeText(message.field(0)).strip();
        if (text.isEmpty()) {
            return;
        }
        if (text.length() > MAX_CHAT) {
            text = text.substring(0, MAX_CHAT);
        }
        String name;
        LocalSession<?, ?> game;
        synchronized (this) {
            name = slots.get(seat).name;
            game = session;
        }
        if (game != null) {
            game.postMessage(name, text);
        } else {
            broadcastChat(name, text);
        }
    }

    // ------------------------------------------------------------------ the game

    /**
     * Deals the game and tells everyone. The session starts while the lock is still held, after
     * START is queued: a player's first move waits for the lock in {@link #playTurn}, so it never
     * reaches a session that has not started, and no move is relayed before START.
     */
    private synchronized void start() {
        // Someone may have left since the last seat was taken: wait for the seat to be filled again.
        if (session != null || closed || firstOpenSeat() >= 0) {
            return;
        }
        List<Seat> seats = new ArrayList<>();
        List<String> described = new ArrayList<>();
        for (Slot slot : slots) {
            boolean computer = slot.kind == SeatKind.COMPUTER;
            seats.add(computer ? Seat.ai(slot.name, slot.difficulty) : Seat.remote(slot.name));
            described.add(Protocol.encodeText(slot.name) + ":" + Protocol.seatKind(computer ? slot.difficulty : null));
        }
        long seed = new SecureRandom().nextLong();
        LocalSession<?, ?> started = create(Rulesets.of(mode), seats, seed);
        session = started;
        status = Status.PLAYING;
        String names = String.join(" ", described);
        seated.forEach((peer, seat) -> peer.send(Protocol.line(Protocol.START, seed, seat, mode.encode(), names)));
        // Safe under the room's lock: the session's listeners never take it.
        started.start();
    }

    private <S, M> LocalSession<S, M> create(Ruleset<S, M> ruleset, List<Seat> seats, long seed) {
        LocalSession<S, M> created = new LocalSession<>(ruleset, seats, seed, computerDelay, computers);
        created.addListener(new Relay<>(ruleset));
        return created;
    }

    private static <S, M> void submit(LocalSession<S, M> game, int seat, String text) {
        M move;
        try {
            move = game.ruleset().decode(text);
        } catch (IllegalArgumentException e) {
            throw new ProtocolException("Malformed move: " + text);
        }
        game.submitRemote(seat, move);
    }

    /** Relays what the authoritative session does to every player. */
    private final class Relay<S, M> implements SessionListener<S, M> {
        private final Ruleset<S, M> ruleset;

        Relay(Ruleset<S, M> ruleset) {
            this.ruleset = ruleset;
        }

        @Override
        public void turnPlayed(S before, M move, S after, List<String> log) {
            broadcast(Protocol.line(Protocol.TURN, ruleset.currentPlayer(before), ruleset.encode(move)));
            lastActivity = clock.instant();
            if (ruleset.isGameOver(after)) {
                finishedAt = lastActivity;
                status = Status.FINISHED;
            }
        }

        @Override
        public void message(String from, String text) {
            broadcast(Protocol.line(Protocol.CHAT, Protocol.encodeText(from), Protocol.encodeText(text)));
        }
    }

    // ------------------------------------------------------------------ ending

    /**
     * Ends the game if it has run its course: nobody came, nothing has happened for too long, or it
     * finished a while ago or everyone has gone.
     *
     * @return whether the room is closed and can be forgotten
     */
    boolean expire(Instant now, Timeouts timeouts) {
        if (closed) {
            return true;
        }
        String reason = switch (status) {
            case WAITING -> seated.isEmpty()
                    ? lastActivity.plus(timeouts.join()).isBefore(now) ? "No one joined in time." : null
                    : lastActivity.plus(timeouts.idle()).isBefore(now) ? "Not enough players joined in time." : null;
            case PLAYING -> lastActivity.plus(timeouts.idle()).isBefore(now) ? "The game was idle for too long." : null;
            case FINISHED -> seated.isEmpty() || finishedAt.plus(timeouts.finished()).isBefore(now)
                    ? "The game is over." : null;
        };
        if (reason != null) {
            close(reason);
        }
        return closed;
    }

    /** Ends the game, telling everyone still connected why. */
    public void close(String reason) {
        List<Peer> peers;
        LocalSession<?, ?> game;
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            peers = List.copyOf(seated.keySet());
            seated.clear();
            game = session;
        }
        if (game != null) {
            game.close();
        }
        for (Peer peer : peers) {
            peer.send(Protocol.line(Protocol.END, Protocol.encodeText(reason)));
            peer.close(reason);
        }
    }

    // ------------------------------------------------------------------ helpers

    private void broadcast(String line) {
        seated.keySet().forEach(peer -> peer.send(line));
    }

    private void broadcastChat(String from, String text) {
        broadcast(Protocol.line(Protocol.CHAT, Protocol.encodeText(from), Protocol.encodeText(text)));
    }

    /** Must hold the lock. Kinds are the LAN host's: OPEN, REMOTE for people, AI for computers. */
    private void broadcastLobby() {
        List<String> fields = new ArrayList<>();
        for (Slot slot : slots) {
            String kind = switch (slot.kind) {
                case OPEN -> "OPEN";
                case PERSON -> "REMOTE";
                case COMPUTER -> "AI";
            };
            fields.add(Protocol.encodeText(slot.name) + ":" + kind);
        }
        broadcast(Protocol.line(Protocol.LOBBY, mode.encode(), String.join(" ", fields)));
    }

    private void reject(Peer peer, String reason) {
        peer.send(Protocol.line(Protocol.REJECT, Protocol.encodeText(reason)));
        peer.close(reason);
    }

    private int firstOpenSeat() {
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).kind == SeatKind.OPEN) {
                return i;
            }
        }
        return -1;
    }

    private String uniqueName(String requested) {
        String candidate = requested;
        for (int n = 2; ; n++) {
            String test = candidate;
            if (slots.stream().noneMatch(s -> s.kind != SeatKind.OPEN && s.name.equalsIgnoreCase(test))) {
                return candidate;
            }
            candidate = requested + " " + n;
        }
    }

    /** A name without control characters, at most {@link #MAX_NAME} characters long. */
    static String cleanName(String name) {
        if (name == null) {
            return "";
        }
        String clean = name.replaceAll("\\p{Cntrl}", "").strip();
        return clean.length() > MAX_NAME ? clean.substring(0, MAX_NAME).strip() : clean;
    }

    /** Computer players are named after gems; the game shows their difficulty beside the name. */
    private static String computerName(int seat) {
        return COMPUTER_NAMES[seat % COMPUTER_NAMES.length];
    }
}
