package dev.lapidary.ui;

import dev.lapidary.session.GameSession;
import dev.lapidary.session.Seat;
import dev.lapidary.session.SessionListener;
import javafx.application.Platform;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Subscribes to a session immediately and replays its events on the JavaFX thread to a target
 * that may be attached later, so no event between the game starting and the view appearing is
 * lost.
 */
final class FxSessionBridge<S, M> implements SessionListener<S, M> {

    private final GameSession<S, M> session;
    private final List<Consumer<SessionListener<S, M>>> pending = new ArrayList<>();
    private SessionListener<S, M> target;

    FxSessionBridge(GameSession<S, M> session) {
        this.session = session;
        session.addListener(this);
    }

    GameSession<S, M> session() {
        return session;
    }

    /** Attaches the receiver of events; call on the JavaFX thread. */
    void attach(SessionListener<S, M> listener) {
        List<Consumer<SessionListener<S, M>>> backlog;
        synchronized (this) {
            target = listener;
            backlog = new ArrayList<>(pending);
            pending.clear();
        }
        backlog.forEach(event -> event.accept(listener));
    }

    void detach() {
        session.removeListener(this);
        synchronized (this) {
            target = null;
            pending.clear();
        }
    }

    private void post(Consumer<SessionListener<S, M>> event) {
        Platform.runLater(() -> {
            SessionListener<S, M> receiver;
            synchronized (this) {
                receiver = target;
                if (receiver == null) {
                    pending.add(event);
                    return;
                }
            }
            event.accept(receiver);
        });
    }

    @Override
    public void started(S state) {
        post(l -> l.started(state));
    }

    @Override
    public void turnPlayed(S before, M move, S after, List<String> log) {
        post(l -> l.turnPlayed(before, move, after, log));
    }

    @Override
    public void message(String from, String text) {
        post(l -> l.message(from, text));
    }

    @Override
    public void commented(String text) {
        post(l -> l.commented(text));
    }

    @Override
    public void turnRejected(String reason) {
        post(l -> l.turnRejected(reason));
    }

    @Override
    public void seatsChanged(List<Seat> seats) {
        post(l -> l.seatsChanged(seats));
    }

    @Override
    public void disconnected(String reason) {
        post(l -> l.disconnected(reason));
    }
}
