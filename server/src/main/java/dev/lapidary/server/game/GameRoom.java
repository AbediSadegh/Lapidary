package dev.lapidary.server.game;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.assistant.Table;
import dev.lapidary.core.IllegalMoveException;
import dev.lapidary.net.Protocol;
import dev.lapidary.net.Protocol.Message;
import dev.lapidary.net.ProtocolException;
import dev.lapidary.online.GameSummary;
import dev.lapidary.online.GameSummary.SeatKind;
import dev.lapidary.online.GameSummary.Status;
import dev.lapidary.online.NewGame;
import dev.lapidary.server.commentary.Commentary;
import dev.lapidary.server.commentary.CommentaryDesk;
import dev.lapidary.session.GameMode;
import dev.lapidary.session.LocalSession;
import dev.lapidary.session.Ruleset;
import dev.lapidary.session.Rulesets;
import dev.lapidary.session.Seat;
import dev.lapidary.session.SessionListener;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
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
 * <p>Each person gets a secret token on joining. If their connection drops, a computer plays their
 * seat while others play on, or the game waits for them if no one else is connected; with the token
 * they take the seat back and are brought up to date.
 *
 * <p>Lines are relayed through {@link #seated}, which is read without this room's lock, because the
 * session reports moves while holding its own lock and the room calls into the session while
 * holding the room's: taking both in the other order would deadlock.
 */
public final class GameRoom {

    static final int MAX_NAME = 20;
    static final int MAX_CHAT = 300;
    /** Log lines kept for the commentator. */
    private static final int RECENT_LOG = 16;
    /** Points in one turn that make a moment worth a line. */
    private static final int BIG_SCORE = 3;
    private static final String[] COMPUTER_NAMES = {"Agate", "Beryl", "Citrine", "Jasper"};
    private static final SecureRandom TOKENS = new SecureRandom();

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
    private final Commentary commentary;
    /** Whether this game has live commentary: asked for, and offered by the server. */
    private final boolean commented;
    /** The latest lines of the game log, for the commentator. Guarded by itself. */
    private final Deque<String> recentLog = new ArrayDeque<>();
    private volatile CommentaryDesk desk;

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
        /** Given to the person who took the seat, to take it back after losing the connection. */
        String token;

        Slot(SeatKind kind, String name, Difficulty difficulty) {
            this.kind = kind;
            this.name = name;
            this.difficulty = difficulty;
        }
    }

    private GameRoom(String code, GameMode mode, String title, boolean listed, List<Slot> slots,
                     Duration computerDelay, ScheduledExecutorService computers, Clock clock, Commentary commentary,
                     boolean commented) {
        this.code = code;
        this.mode = mode;
        this.title = title;
        this.listed = listed;
        this.slots.addAll(slots);
        this.computerDelay = computerDelay;
        this.computers = computers;
        this.clock = clock;
        this.commentary = commentary;
        this.commented = commented;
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
        return create(code, request, computerDelay, computers, clock, Commentary.none(clock));
    }

    /**
     * Sets up a game from a request, with live commentary if it asks for it and the server offers it.
     *
     * @throws IllegalArgumentException if the request is not a game that can be played
     */
    static GameRoom create(String code, NewGame request, Duration computerDelay, ScheduledExecutorService computers,
                           Clock clock, Commentary commentary) {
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
        return new GameRoom(code, mode, title, request.listed(), slots, computerDelay, computers, clock, commentary,
                request.commentary() && commentary.available());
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
        return new GameSummary(code, title, mode.encode(), status, seats, listed, commented);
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
            switch (message.command()) {
                case Protocol.HELLO -> join(peer, message);
                case Protocol.REJOIN -> rejoin(peer, message);
                default -> throw new ProtocolException("Expected HELLO or REJOIN");
            }
            return;
        }
        switch (message.command()) {
            case Protocol.TURN -> playTurn(peer, seat, message);
            case Protocol.CHAT -> chat(seat, message);
            default -> throw new ProtocolException("Unexpected " + message.command());
        }
    }

    /**
     * A connection closed. In the lobby its seat is freed. Mid-game a computer plays the seat while
     * others play on; if no one else is connected the game waits for the player instead, unless they
     * left on purpose, which ends it. Either way they can take the seat back with their token.
     *
     * @param deliberately whether the player closed the connection, rather than losing it
     */
    public void left(Peer peer, boolean deliberately) {
        Integer seat = seated.remove(peer);
        if (seat == null) {
            return;
        }
        String name;
        boolean inLobby;
        boolean end;
        synchronized (this) {
            Slot slot = slots.get(seat);
            name = slot.name;
            inLobby = session == null;
            boolean nobodyLeft = seated.isEmpty();
            end = nobodyLeft && status != Status.FINISHED && (inLobby || deliberately);
            if (inLobby) {
                slot.kind = SeatKind.OPEN;
                slot.name = "";
                slot.token = null;
                broadcastLobby();
            } else if (status == Status.PLAYING && !nobodyLeft) {
                // Under the lock, so a player rejoining cannot slip in between and lose the seat again.
                slot.kind = SeatKind.COMPUTER;
                slot.difficulty = Difficulty.NORMAL;
                broadcast(Protocol.line(Protocol.REPLACED, seat));
                session.replaceWithAi(seat, Difficulty.NORMAL);
            }
        }
        if (end) {
            close("Everyone left.");
        } else if (inLobby) {
            broadcastChat("", name + " left.");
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
            slot.token = newToken();
            seated.put(peer, open);
            peer.send(Protocol.line(Protocol.WELCOME, open, slot.token));
            broadcastLobby();
            full = firstOpenSeat() < 0;
        }
        broadcastChat("", name + " joined.");
        if (full) {
            start();
        }
    }

    /**
     * Gives a player their seat back, with the token they were given on joining: a computer that
     * took it over stops, and a connection still holding it, which the network silently dropped,
     * is closed. The player gets the game so far and plays on.
     */
    private void rejoin(Peer peer, Message message) {
        if (!Protocol.VERSION.equals(message.field(0))) {
            reject(peer, "This server runs " + Protocol.VERSION + "; update Lapidary to play here.");
            return;
        }
        String token = message.field(1);
        Peer previous;
        synchronized (this) {
            if (closed) {
                reject(peer, "The game has ended.");
                return;
            }
            int seat = seatWithToken(token);
            if (seat < 0) {
                reject(peer, "There is no seat in this game for you to take back.");
                return;
            }
            if (session == null) {
                reject(peer, "The game has not started yet: join it again.");
                return;
            }
            Slot slot = slots.get(seat);
            boolean computerPlaying = slot.kind == SeatKind.COMPUTER;
            slot.kind = SeatKind.PERSON;
            previous = peerAt(seat);
            if (previous != null) {
                seated.remove(previous);
            }
            catchUp(session, peer, seat, computerPlaying);
        }
        if (previous != null) {
            previous.close("You rejoined the game from another connection.");
        }
    }

    /**
     * Sends a returning player the game so far and seats them, while the session's lock keeps any
     * move from coming in between. Everyone else hears they are back first.
     */
    private <S, M> void catchUp(LocalSession<S, M> game, Peer peer, int seat, boolean computerPlaying) {
        Ruleset<S, M> ruleset = game.ruleset();
        List<String> names = slots.stream().map(slot -> slot.name).toList();
        String seats = describeSeats();
        game.returnToPlayer(seat, history -> {
            if (computerPlaying) {
                broadcast(Protocol.line(Protocol.RETURNED, seat));
            }
            peer.send(Protocol.line(Protocol.RESUME, history.size(), game.seed(), seat, mode.encode(), seats));
            // TURN names the seat that moved, which only replaying the game tells.
            S state = ruleset.newGame(names, game.seed());
            for (M move : history) {
                peer.send(Protocol.line(Protocol.TURN, ruleset.currentPlayer(state), ruleset.encode(move)));
                state = ruleset.apply(state, move);
            }
            seated.put(peer, seat);
        });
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
        for (Slot slot : slots) {
            seats.add(slot.kind == SeatKind.COMPUTER ? Seat.ai(slot.name, slot.difficulty) : Seat.remote(slot.name));
        }
        long seed = new SecureRandom().nextLong();
        LocalSession<?, ?> started = create(Rulesets.of(mode), seats, seed);
        session = started;
        status = Status.PLAYING;
        String names = describeSeats();
        seated.forEach((peer, seat) -> peer.send(Protocol.line(Protocol.START, seed, seat, mode.encode(), names)));
        // Safe under the room's lock: the session's listeners never take it.
        started.start();
        if (commented) {
            CommentaryDesk opened = commentary.open(mode,
                    line -> broadcast(Protocol.line(Protocol.COMMENT, Protocol.encodeText(line))));
            desk = opened;
            opened.started(table(started.state()));
        }
    }

    /** The game as the commentator sees it: what every player sees, and the latest turns. */
    private Table table(Object state) {
        List<String> seats = new ArrayList<>();
        synchronized (this) {
            for (Slot slot : slots) {
                seats.add(slot.kind == SeatKind.COMPUTER ? "the computer (" + slot.difficulty.label() + ")"
                        : "a person online");
            }
        }
        List<String> recent;
        synchronized (recentLog) {
            recent = List.copyOf(recentLog);
        }
        return new Table(mode, state, Table.EVERYONE, seats, recent);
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
            CommentaryDesk commentator = desk;
            if (commentator != null) {
                synchronized (recentLog) {
                    log.forEach(recentLog::addLast);
                    while (recentLog.size() > RECENT_LOG) {
                        recentLog.removeFirst();
                    }
                }
                // Only hands over a copy: the line is written elsewhere, never under the session's lock.
                commentator.played(table(after), worthALine(before, after));
            }
        }

        /** A new round, or a big score: moments the commentator speaks to. */
        private boolean worthALine(S before, S after) {
            if (ruleset.currentPlayer(after) == 0 && ruleset.currentPlayer(before) != 0) {
                return true;
            }
            for (int seat = 0; seat < slots.size(); seat++) {
                if (ruleset.points(after, seat) - ruleset.points(before, seat) >= BIG_SCORE) {
                    return true;
                }
            }
            return false;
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
        CommentaryDesk commentator = desk;
        if (commentator != null) {
            commentator.close();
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

    /** Every seat as START and RESUME describe it: its name, and whether a person or a computer plays it. */
    private String describeSeats() {
        List<String> described = new ArrayList<>();
        for (Slot slot : slots) {
            boolean computer = slot.kind == SeatKind.COMPUTER;
            described.add(Protocol.encodeText(slot.name) + ":" + Protocol.seatKind(computer ? slot.difficulty : null));
        }
        return String.join(" ", described);
    }

    private static String newToken() {
        byte[] bytes = new byte[18];
        TOKENS.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** The seat a token was given for, or -1. Compared in constant time, so timing reveals nothing. */
    private int seatWithToken(String token) {
        byte[] given = token.getBytes(StandardCharsets.UTF_8);
        int found = -1;
        for (int i = 0; i < slots.size(); i++) {
            String own = slots.get(i).token;
            if (own != null && MessageDigest.isEqual(own.getBytes(StandardCharsets.UTF_8), given)) {
                found = i;
            }
        }
        return found;
    }

    /** The connection holding a seat, if any. */
    private Peer peerAt(int seat) {
        for (Map.Entry<Peer, Integer> entry : seated.entrySet()) {
            if (entry.getValue() == seat) {
                return entry.getKey();
            }
        }
        return null;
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
