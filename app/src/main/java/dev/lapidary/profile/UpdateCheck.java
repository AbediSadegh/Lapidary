package dev.lapidary.profile;

import dev.lapidary.update.Release;
import dev.lapidary.update.Version;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.prefs.Preferences;

/**
 * Decides when to ask whether a newer release is out, at most once a day, and which release to tell
 * the player about: the newest, if it is newer than this copy of the game and the player has not
 * set it aside. The answer is remembered, so the notice stays without asking again.
 */
public final class UpdateCheck {

    /** How long an answer is trusted before asking again. */
    static final Duration INTERVAL = Duration.ofDays(1);

    private static final String CHECKED_AT = "checkedAt";
    private static final String LATEST_VERSION = "latestVersion";
    private static final String LATEST_PAGE = "latestPage";
    private static final String SET_ASIDE = "setAsideVersion";

    private final Preferences node;
    private final Version current;
    private final Clock clock;

    public UpdateCheck(Preferences node, Version current, Clock clock) {
        this.node = Objects.requireNonNull(node);
        this.current = Objects.requireNonNull(current);
        this.clock = Objects.requireNonNull(clock);
    }

    /** The check for this user and this copy of the game. */
    public static UpdateCheck standard(Version current) {
        return new UpdateCheck(Preferences.userRoot().node("dev/lapidary/updates"), current, Clock.systemUTC());
    }

    /** This copy's version. */
    public Version current() {
        return current;
    }

    /** Whether it is time to ask again: never asked, a day has passed, or the clock was turned back. */
    public boolean due() {
        long checked = node.getLong(CHECKED_AT, 0);
        Instant now = clock.instant();
        Instant last = Instant.ofEpochMilli(checked);
        return checked == 0 || !last.plus(INTERVAL).isAfter(now) || last.isAfter(now);
    }

    /** Remembers the newest release, or that there is none, as the answer of now. */
    public void record(Optional<Release> latest) {
        node.putLong(CHECKED_AT, clock.millis());
        if (latest.isPresent()) {
            node.put(LATEST_VERSION, latest.get().version().toString());
            node.put(LATEST_PAGE, latest.get().page().toString());
        } else {
            node.remove(LATEST_VERSION);
            node.remove(LATEST_PAGE);
        }
    }

    /** The release to tell the player about, if any. */
    public Optional<Release> notice() {
        Optional<Version> latest = Version.parse(node.get(LATEST_VERSION, null));
        if (latest.isEmpty() || !latest.get().isNewerThan(current)) {
            return Optional.empty();
        }
        Optional<Version> setAside = Version.parse(node.get(SET_ASIDE, null));
        if (setAside.isPresent() && !latest.get().isNewerThan(setAside.get())) {
            return Optional.empty();
        }
        return page().map(page -> new Release(latest.get(), page));
    }

    /** Sets a release aside: the player hears about the next one instead. */
    public void setAside(Release release) {
        node.put(SET_ASIDE, release.version().toString());
    }

    /** The remembered download page; only an https address is opened. */
    private Optional<URI> page() {
        try {
            URI page = URI.create(node.get(LATEST_PAGE, ""));
            return "https".equals(page.getScheme()) ? Optional.of(page) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
