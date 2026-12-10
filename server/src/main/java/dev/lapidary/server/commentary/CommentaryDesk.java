package dev.lapidary.server.commentary;

import dev.lapidary.assistant.AssistantException;
import dev.lapidary.assistant.Commentator;
import dev.lapidary.assistant.Commentator.Moment;
import dev.lapidary.assistant.Table;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * One game's commentary. The game tells it what happens; it decides when a line is worth writing
 * and writes one at a time: at most one every {@code minInterval}, at most {@code maxLines} in all,
 * one always kept for the end. The end of the game is never missed: if a line is being written then,
 * it waits for it. After three failures in a row the desk stops.
 */
public final class CommentaryDesk {

    private static final Logger LOG = LoggerFactory.getLogger(CommentaryDesk.class);
    private static final int FAILURES_BEFORE_GIVING_UP = 3;

    private final Commentator commentator;
    private final Consumer<String> say;
    private final CommentaryProperties settings;
    private final Clock clock;
    private final Executor writers;

    private final List<String> lines = new ArrayList<>();
    private Instant lastLine = Instant.MIN;
    private boolean writing;
    private Table waiting;
    private Moment waitingMoment;
    private int failures;
    private boolean closed;

    CommentaryDesk(Commentator commentator, Consumer<String> say, CommentaryProperties settings, Clock clock,
                   Executor writers) {
        this.commentator = Objects.requireNonNull(commentator);
        this.say = Objects.requireNonNull(say);
        this.settings = Objects.requireNonNull(settings);
        this.clock = Objects.requireNonNull(clock);
        this.writers = Objects.requireNonNull(writers);
    }

    /** The game began. */
    public synchronized void started(Table table) {
        want(table, Moment.OPENING);
    }

    /**
     * A turn was played.
     *
     * @param worthALine whether it is a moment to comment on, such as a new round or a big score
     */
    public synchronized void played(Table table, boolean worthALine) {
        if (table.isOver()) {
            want(table, Moment.FINALE);
        } else if (worthALine) {
            want(table, Moment.PLAY);
        }
    }

    /** The game ended or was abandoned: nothing more is said. */
    public synchronized void close() {
        closed = true;
        waiting = null;
    }

    /** The lines said so far, oldest first. */
    public synchronized List<String> lines() {
        return List.copyOf(lines);
    }

    private void want(Table table, Moment moment) {
        if (closed || !room(moment)) {
            return;
        }
        if (writing) {
            // Keep the latest moment; the finale is never replaced by a lesser one.
            if (waitingMoment != Moment.FINALE) {
                waiting = table;
                waitingMoment = moment;
            }
            return;
        }
        if (moment == Moment.PLAY && clock.instant().isBefore(lastLine.plus(settings.minInterval()))) {
            return; // too soon after the last line; the next moment will do
        }
        writing = true;
        List<String> earlier = List.copyOf(lines);
        writers.execute(() -> write(table, moment, earlier));
    }

    /** Lines left for this moment: the last line of the game is kept for its end. */
    private boolean room(Moment moment) {
        int left = settings.maxLines() - lines.size();
        return moment == Moment.FINALE ? left > 0 : left > 1;
    }

    private void write(Table table, Moment moment, List<String> earlier) {
        String line = null;
        try {
            line = commentator.comment(table, moment, earlier);
        } catch (AssistantException | RuntimeException e) {
            LOG.warn("No commentary line: {}", e.getMessage());
        }
        synchronized (this) {
            writing = false;
            if (line == null || line.isBlank()) {
                if (++failures >= FAILURES_BEFORE_GIVING_UP) {
                    LOG.warn("Commentary stopped for this game after {} failures in a row", failures);
                    closed = true;
                }
            } else if (!closed) {
                failures = 0;
                lines.add(line);
                lastLine = clock.instant();
                say.accept(line);
            }
            if (waiting != null && !closed) {
                Table next = waiting;
                Moment nextMoment = waitingMoment;
                waiting = null;
                waitingMoment = null;
                want(next, nextMoment);
            }
        }
    }
}
