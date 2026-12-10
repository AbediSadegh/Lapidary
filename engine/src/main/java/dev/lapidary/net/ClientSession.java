package dev.lapidary.net;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.IllegalMoveException;
import dev.lapidary.session.GameSession;
import dev.lapidary.session.Ruleset;
import dev.lapidary.session.Seat;
import dev.lapidary.session.SessionListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A joined game, mirrored from the host. The local copy only changes when the host confirms a
 * move, so every machine applies the same moves in the same order.
 *
 * @param <S> the game state
 * @param <M> a move
 */
public final class ClientSession<S, M> implements GameSession<S, M> {

    private final NetworkClient client;
    private final Ruleset<S, M> ruleset;
    private final int mySeat;
    private final List<Seat> seats = new ArrayList<>();
    private final List<SessionListener<S, M>> listeners = new CopyOnWriteArrayList<>();
    private S state;
    private boolean pending;
    private boolean connected = true;

    /** @param computers each seat's computer difficulty, or null where a person plays */
    ClientSession(NetworkClient client, Ruleset<S, M> ruleset, List<String> names, List<Difficulty> computers, long seed,
                  int mySeat) {
        this.client = Objects.requireNonNull(client);
        this.ruleset = Objects.requireNonNull(ruleset);
        if (mySeat < 0 || mySeat >= names.size()) {
            throw new ProtocolException("Invalid seat " + mySeat);
        }
        this.mySeat = mySeat;
        for (int i = 0; i < names.size(); i++) {
            seats.add(i == mySeat ? Seat.human(names.get(i))
                    : computers.get(i) != null ? Seat.ai(names.get(i), computers.get(i)) : Seat.remote(names.get(i)));
        }
        try {
            this.state = ruleset.newGame(names, seed);
        } catch (IllegalArgumentException e) {
            throw new ProtocolException(e.getMessage());
        }
    }

    public int mySeat() {
        return mySeat;
    }

    @Override
    public Ruleset<S, M> ruleset() {
        return ruleset;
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
        return connected && !pending && !ruleset.isGameOver(state) && ruleset.currentPlayer(state) == mySeat;
    }

    @Override
    public int viewerSeat() {
        return mySeat;
    }

    @Override
    public synchronized void submit(M move) {
        if (!awaitingLocalTurn()) {
            listeners.forEach(l -> l.turnRejected(pending ? "Waiting for the host." : "It is not your turn."));
            return;
        }
        try {
            ruleset.apply(state, move); // check locally for an instant answer
        } catch (IllegalMoveException e) {
            listeners.forEach(l -> l.turnRejected(e.getMessage()));
            return;
        }
        pending = true;
        client.send(Protocol.line(Protocol.TURN, ruleset.encode(move)));
    }

    @Override
    public void sendChat(String text) {
        client.sendChat(text);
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
    public void close() {
        synchronized (this) {
            connected = false;
        }
        client.close();
    }

    synchronized void receiveTurn(int seat, String text) {
        if (seat != ruleset.currentPlayer(state)) {
            throw new ProtocolException("Host sent a move for seat " + seat + " out of order");
        }
        M move;
        try {
            move = ruleset.decode(text);
        } catch (IllegalArgumentException e) {
            throw new ProtocolException("Malformed move: " + text);
        }
        S before = state;
        S after;
        try {
            after = ruleset.apply(before, move);
        } catch (IllegalMoveException e) {
            throw new ProtocolException("Out of sync with the host: " + e.getMessage());
        }
        state = after;
        if (seat == mySeat) {
            pending = false;
        }
        List<String> log = ruleset.describe(before, move, after);
        listeners.forEach(l -> l.turnPlayed(before, move, after, log));
    }

    synchronized void receiveDenied(String reason) {
        pending = false;
        listeners.forEach(l -> l.turnRejected(reason));
    }

    synchronized void receiveReplaced(int seat) {
        if (seat < 0 || seat >= seats.size()) {
            throw new ProtocolException("Invalid seat " + seat);
        }
        seats.set(seat, Seat.ai(seats.get(seat).name(), Difficulty.NORMAL));
        List<Seat> snapshot = List.copyOf(seats);
        listeners.forEach(l -> l.seatsChanged(snapshot));
    }

    /** The seat's player is back, so a person plays it again; the host says so for other seats only. */
    synchronized void receiveReturned(int seat) {
        if (seat < 0 || seat >= seats.size()) {
            throw new ProtocolException("Invalid seat " + seat);
        }
        if (seat != mySeat) {
            seats.set(seat, Seat.remote(seats.get(seat).name()));
        }
        List<Seat> snapshot = List.copyOf(seats);
        listeners.forEach(l -> l.seatsChanged(snapshot));
    }

    /**
     * The secret an online server gave this player, with which a lost connection can take the seat
     * back; none in LAN games.
     */
    public Optional<String> rejoinToken() {
        return client.rejoinToken();
    }

    void receiveComment(String text) {
        listeners.forEach(l -> l.commented(text));
    }

    void receiveChat(String from, String text) {
        listeners.forEach(l -> l.message(from, text));
    }

    void receiveDisconnect(String reason) {
        boolean notify;
        synchronized (this) {
            notify = connected;
            connected = false;
        }
        if (notify && !ruleset.isGameOver(state())) {
            listeners.forEach(l -> l.disconnected(reason));
        }
    }
}
