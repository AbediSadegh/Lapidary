package dev.lapidary.session;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps a saved copy of a local game up to date after every move, so it can be resumed after the
 * player leaves or the program closes. Saves are written on a background thread in the order the
 * moves were played; once the game is over the save is removed.
 */
public final class AutoSaver<S, M> implements SessionListener<S, M>, AutoCloseable {

    /** Where saves go. Called on the saver's thread only. */
    public interface Target {
        void store(SavedGame game) throws IOException;

        void clear();
    }

    private static final Logger LOG = Logger.getLogger(AutoSaver.class.getName());

    private final LocalSession<S, M> session;
    private final Target target;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("lapidary-save").daemon(true).factory());

    private AutoSaver(LocalSession<S, M> session, Target target) {
        this.session = Objects.requireNonNull(session);
        this.target = Objects.requireNonNull(target);
    }

    /** Saves the game now and after every move from here on. */
    public static <S, M> AutoSaver<S, M> attach(LocalSession<S, M> session, Target target) {
        AutoSaver<S, M> saver = new AutoSaver<>(session, target);
        session.addListener(saver);
        saver.save(session.state());
        return saver;
    }

    @Override
    public void turnPlayed(S before, M move, S after, List<String> log) {
        save(after);
    }

    @Override
    public void seatsChanged(List<Seat> seats) {
        save(session.state());
    }

    private void save(S state) {
        // Runs where the session reports the move, so the snapshot matches it exactly.
        if (session.ruleset().isGameOver(state)) {
            submit(target::clear);
            return;
        }
        SavedGame snapshot = SavedGame.of(session);
        submit(() -> {
            try {
                target.store(snapshot);
            } catch (IOException | RuntimeException e) {
                LOG.log(Level.WARNING, "Could not save the game", e);
            }
        });
    }

    private void submit(Runnable task) {
        try {
            writer.execute(task);
        } catch (RejectedExecutionException e) {
            LOG.log(Level.FINE, "Save after closing ignored", e);
        }
    }

    /** Stops saving, after writing any save still waiting. */
    @Override
    public void close() {
        // The session reports moves while holding its lock: taking it here lets a report in
        // progress, perhaps the one that ends the game, finish handing over its save first.
        synchronized (session) {
            session.removeListener(this);
        }
        writer.shutdown();
        try {
            if (!writer.awaitTermination(3, TimeUnit.SECONDS)) {
                LOG.warning("Saving the game took too long");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
