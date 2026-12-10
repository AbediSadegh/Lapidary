package dev.lapidary.session;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.IllegalMoveException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The authoritative session: it owns the game state, runs the computer players and accepts moves
 * from local people and, when hosting, from network players. Offline games and hosted LAN games
 * both use it.
 *
 * @param <S> the game state
 * @param <M> a move
 */
public final class LocalSession<S, M> implements GameSession<S, M> {

    private static final Logger LOG = Logger.getLogger(LocalSession.class.getName());

    private final Ruleset<S, M> ruleset;
    private final long seed;
    private final List<Seat> seats;
    private final List<Ruleset.Bot<S, M>> bots;
    private final List<M> history = new ArrayList<>();
    private volatile Duration aiDelay;
    private final ScheduledExecutorService aiExecutor;
    private final boolean ownsExecutor;
    private final List<SessionListener<S, M>> listeners = new CopyOnWriteArrayList<>();

    private S state;
    private int lastLocalSeat;
    private int lastMover = -1;
    private boolean started;
    private boolean closed;

    /**
     * @param aiDelay pause before a computer player starts its turn, so people can follow the
     *                game; further moves within the same turn wait half as long
     */
    public LocalSession(Ruleset<S, M> ruleset, List<Seat> seats, long seed, Duration aiDelay) {
        this(ruleset, seats, seed, aiDelay, Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform()
                .name("lapidary-ai").daemon(true).factory()), true);
    }

    /**
     * A session whose computer players think on a shared executor, as a server running many games
     * does. Closing the session leaves the executor running.
     */
    public LocalSession(Ruleset<S, M> ruleset, List<Seat> seats, long seed, Duration aiDelay,
                        ScheduledExecutorService aiExecutor) {
        this(ruleset, seats, seed, aiDelay, aiExecutor, false);
    }

    private LocalSession(Ruleset<S, M> ruleset, List<Seat> seats, long seed, Duration aiDelay,
                         ScheduledExecutorService aiExecutor, boolean ownsExecutor) {
        this.ruleset = Objects.requireNonNull(ruleset);
        this.seed = seed;
        this.seats = new ArrayList<>(seats);
        this.aiDelay = Objects.requireNonNull(aiDelay);
        this.state = ruleset.newGame(seats.stream().map(Seat::name).toList(), seed);
        this.bots = new ArrayList<>();
        for (int i = 0; i < seats.size(); i++) {
            bots.add(ruleset.bot(seats.get(i).difficulty(), seed * 31 + i));
        }
        this.lastLocalSeat = firstSeatOf(SeatKind.LOCAL_HUMAN);
        this.aiExecutor = Objects.requireNonNull(aiExecutor);
        this.ownsExecutor = ownsExecutor;
    }

    /**
     * A session that continues a game from the moves played so far. Like a new session it starts
     * only when {@link #start()} is called.
     *
     * @throws dev.lapidary.core.IllegalMoveException if the moves do not follow from the deal
     */
    public static <S, M> LocalSession<S, M> resume(Ruleset<S, M> ruleset, List<Seat> seats, long seed,
                                                   List<M> moves, Duration aiDelay) {
        LocalSession<S, M> session = new LocalSession<>(ruleset, seats, seed, aiDelay);
        for (M move : moves) {
            int seat = ruleset.currentPlayer(session.state);
            session.state = ruleset.apply(session.state, move);
            session.history.add(move);
            session.lastMover = seat;
            if (session.seats.get(seat).kind() == SeatKind.LOCAL_HUMAN) {
                session.lastLocalSeat = seat;
            }
        }
        return session;
    }

    /** Whether {@link #close()} has been called. */
    public synchronized boolean isClosed() {
        return closed;
    }

    /** Starts the game; computer players begin moving. Call after registering listeners. */
    public synchronized void start() {
        if (!started) {
            started = true;
            S initial = state;
            listeners.forEach(l -> l.started(initial));
            scheduleAiIfNeeded();
        }
    }

    @Override
    public Ruleset<S, M> ruleset() {
        return ruleset;
    }

    public long seed() {
        return seed;
    }

    /** Every move played so far, in order: replaying them on the same deal gives the same game. */
    public synchronized List<M> moves() {
        return List.copyOf(history);
    }

    /** Changes how long computer players pause before moving; applies from their next move. */
    public void setAiDelay(Duration delay) {
        aiDelay = Objects.requireNonNull(delay);
    }

    @Override
    public synchronized S state() {
        return state;
    }

    @Override
    public synchronized List<Seat> seats() {
        return List.copyOf(seats);
    }

    @Override
    public synchronized boolean awaitingLocalTurn() {
        return started && !closed && !ruleset.isGameOver(state)
                && seats.get(ruleset.currentPlayer(state)).kind() == SeatKind.LOCAL_HUMAN;
    }

    @Override
    public synchronized int viewerSeat() {
        int current = ruleset.currentPlayer(state);
        if (seats.get(current).kind() == SeatKind.LOCAL_HUMAN) {
            return current;
        }
        return lastLocalSeat;
    }

    @Override
    public synchronized void submit(M move) {
        if (!awaitingLocalTurn()) {
            notifyRejected("It is not your turn.");
            return;
        }
        try {
            play(ruleset.currentPlayer(state), move);
        } catch (IllegalMoveException e) {
            notifyRejected(e.getMessage());
        }
    }

    /**
     * Plays a move for a network seat.
     *
     * @throws IllegalMoveException if it is not that seat's turn or the move breaks the rules
     */
    public synchronized void submitRemote(int seat, M move) {
        if (!started || closed || ruleset.isGameOver(state) || ruleset.currentPlayer(state) != seat
                || seats.get(seat).kind() != SeatKind.REMOTE) {
            throw new IllegalMoveException("It is not your turn.");
        }
        play(seat, move);
    }

    /** Hands a seat to a computer player, for example when its network player leaves. */
    public synchronized void replaceWithAi(int seat, Difficulty difficulty) {
        Seat old = seats.get(seat);
        seats.set(seat, Seat.ai(old.name(), difficulty));
        bots.set(seat, ruleset.bot(difficulty, seed * 31 + seat + 1000));
        listeners.forEach(l -> l.seatsChanged(List.copyOf(seats)));
        postMessage("", old.name() + " left the game; a computer player (" + difficulty.label()
                + ") takes over the seat.");
        scheduleAiIfNeeded();
    }

    /**
     * Gives a seat back to its network player, who lost the connection and has come back: a
     * computer that took over stops playing it. While this session's lock is held, so no move can
     * be played in between, {@code catchUp} receives every move so far, to bring the player's copy
     * of the game up to date. Only call it for a seat a network player had.
     */
    public synchronized void returnToPlayer(int seat, Consumer<List<M>> catchUp) {
        Seat old = seats.get(seat);
        catchUp.accept(List.copyOf(history));
        if (old.kind() == SeatKind.AI) {
            seats.set(seat, Seat.remote(old.name()));
            listeners.forEach(l -> l.seatsChanged(List.copyOf(seats)));
            postMessage("", old.name() + " is back and plays again.");
        }
    }

    @Override
    public void sendChat(String text) {
        String name;
        synchronized (this) {
            name = seats.get(lastLocalSeat >= 0 ? lastLocalSeat : 0).name();
        }
        postMessage(name, text);
    }

    /** Delivers a chat line or system notice to every listener, including network clients. */
    public synchronized void postMessage(String from, String text) {
        listeners.forEach(l -> l.message(from, text));
    }

    @Override
    public void addListener(SessionListener<S, M> listener) {
        listeners.add(Objects.requireNonNull(listener));
    }

    @Override
    public void removeListener(SessionListener<S, M> listener) {
        listeners.remove(listener);
    }

    @Override
    public synchronized void close() {
        closed = true;
        if (ownsExecutor) {
            aiExecutor.shutdownNow();
        }
    }

    private void play(int seat, M move) {
        S before = state;
        S after = ruleset.apply(before, move);
        state = after;
        history.add(move);
        lastMover = seat;
        if (seats.get(seat).kind() == SeatKind.LOCAL_HUMAN) {
            lastLocalSeat = seat;
        }
        List<String> log = ruleset.describe(before, move, after);
        // Listeners are notified while holding the lock so every observer sees moves in order.
        listeners.forEach(l -> l.turnPlayed(before, move, after, log));
        scheduleAiIfNeeded();
    }

    private void scheduleAiIfNeeded() {
        if (!started || closed || ruleset.isGameOver(state)) {
            return;
        }
        int seat = ruleset.currentPlayer(state);
        if (seats.get(seat).kind() != SeatKind.AI) {
            return;
        }
        int expectedMove = ruleset.moveCount(state);
        long delay = seat == lastMover ? aiDelay.toMillis() / 2 : aiDelay.toMillis();
        try {
            aiExecutor.schedule(() -> runAi(seat, expectedMove), delay, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            LOG.log(Level.FINE, "Computer player not scheduled: the executor has stopped", e);
        }
    }

    private void runAi(int seat, int expectedMove) {
        S snapshot;
        Ruleset.Bot<S, M> bot;
        synchronized (this) {
            if (closed || ruleset.moveCount(state) != expectedMove || seats.get(seat).kind() != SeatKind.AI) {
                return; // the position changed while this task was waiting
            }
            snapshot = state;
            bot = bots.get(seat);
        }
        try {
            M move = bot.choose(snapshot); // think without holding the lock
            synchronized (this) {
                // Its player may have come back while the computer was thinking.
                if (!closed && state == snapshot && seats.get(seat).kind() == SeatKind.AI) {
                    play(seat, move);
                }
            }
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Computer player failed", e);
            postMessage("", "A computer player failed: " + e.getMessage());
        }
    }

    private void notifyRejected(String reason) {
        listeners.forEach(l -> l.turnRejected(reason));
    }

    private int firstSeatOf(SeatKind kind) {
        for (int i = 0; i < seats.size(); i++) {
            if (seats.get(i).kind() == kind) {
                return i;
            }
        }
        return 0;
    }
}
