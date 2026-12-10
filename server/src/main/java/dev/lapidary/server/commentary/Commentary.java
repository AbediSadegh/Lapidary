package dev.lapidary.server.commentary;

import dev.lapidary.assistant.Claude;
import dev.lapidary.assistant.Commentator;
import dev.lapidary.assistant.LanguageModel;
import dev.lapidary.session.GameMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Live commentary for the online games that ask for it, written by Claude as {@link Commentator}.
 * Without an API key it is not offered, and games are played without it. Lines are written on
 * virtual threads, never on a game's own.
 */
public final class Commentary implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(Commentary.class);

    private final LanguageModel model;
    private final CommentaryProperties settings;
    private final Clock clock;
    private final Executor writers;
    private final Runnable release;

    /**
     * @param model   writes the lines; null when commentary is not offered
     * @param writers where lines are written; never a game's own thread
     */
    public Commentary(LanguageModel model, CommentaryProperties settings, Clock clock, Executor writers) {
        this(model, settings, clock, writers, () -> { });
    }

    private Commentary(LanguageModel model, CommentaryProperties settings, Clock clock, Executor writers,
                       Runnable release) {
        this.model = model;
        this.settings = Objects.requireNonNull(settings);
        this.clock = Objects.requireNonNull(clock);
        this.writers = Objects.requireNonNull(writers);
        this.release = Objects.requireNonNull(release);
    }

    /** No commentary: for a server without a Claude API key, and for tests. */
    public static Commentary none(Clock clock) {
        return new Commentary(null, CommentaryProperties.defaults(), clock, Runnable::run);
    }

    /** Commentary as the settings and the environment allow: offered only with an API key. */
    public static Commentary from(CommentaryProperties settings, Clock clock) {
        String key = settings.apiKey().isEmpty() ? Optional.ofNullable(System.getenv("ANTHROPIC_API_KEY")).orElse("")
                : settings.apiKey();
        if (!settings.enabled() || key.isBlank()) {
            LOG.info("Live commentary is off: {}", settings.enabled() ? "no Claude API key" : "turned off");
            return none(clock);
        }
        Claude claude = Claude.connect(Optional.of(key), settings.claudeModel());
        ExecutorService writers = Executors.newVirtualThreadPerTaskExecutor();
        LOG.info("Live commentary is offered, written by {}", settings.claudeModel().label());
        return new Commentary(claude, settings, clock, writers, () -> {
            writers.shutdownNow();
            claude.close();
        });
    }

    /** Whether games here may have live commentary. */
    public boolean available() {
        return model != null;
    }

    /**
     * A desk for one game's commentary.
     *
     * @param say broadcasts a line to the game's players
     * @throws IllegalStateException if commentary is not offered
     */
    public CommentaryDesk open(GameMode mode, Consumer<String> say) {
        if (model == null) {
            throw new IllegalStateException("Commentary is not offered");
        }
        return new CommentaryDesk(new Commentator(model, mode), say, settings, clock, writers);
    }

    /** Stops writing lines and lets go of the connection to Claude. */
    @Override
    public void close() {
        release.run();
    }
}
