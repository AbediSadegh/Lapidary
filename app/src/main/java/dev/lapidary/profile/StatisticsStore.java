package dev.lapidary.profile;

import dev.lapidary.profile.Statistics.Tally;
import dev.lapidary.session.GameMode.Family;

import java.util.Locale;
import java.util.Objects;
import java.util.prefs.Preferences;

/** Keeps the statistics in the user's preferences store, beside the settings. */
public final class StatisticsStore {

    private final Preferences node;

    public StatisticsStore(Preferences node) {
        this.node = Objects.requireNonNull(node);
    }

    public static StatisticsStore standard() {
        return new StatisticsStore(Preferences.userRoot().node("dev/lapidary/statistics"));
    }

    public synchronized Statistics load() {
        Statistics stats = Statistics.NONE;
        for (Family family : Family.values()) {
            stats = stats.with(family, load(family));
        }
        return stats;
    }

    /** Adds a finished game to the record and returns the new statistics. */
    public synchronized Statistics record(Family family, boolean won, int score, int length) {
        Tally tally = load(family).after(won, score, length);
        String p = prefix(family);
        node.putInt(p + "played", tally.played());
        node.putInt(p + "won", tally.won());
        node.putInt(p + "bestScore", tally.bestScore());
        node.putInt(p + "fastestWin", tally.fastestWin());
        node.putInt(p + "streak", tally.streak());
        node.putInt(p + "bestStreak", tally.bestStreak());
        return load();
    }

    public synchronized void reset() {
        for (Family family : Family.values()) {
            String p = prefix(family);
            for (String key : new String[] {"played", "won", "bestScore", "fastestWin", "streak", "bestStreak"}) {
                node.remove(p + key);
            }
        }
    }

    private Tally load(Family family) {
        String p = prefix(family);
        return new Tally(
                Math.max(0, node.getInt(p + "played", 0)),
                Math.max(0, node.getInt(p + "won", 0)),
                Math.max(0, node.getInt(p + "bestScore", 0)),
                Math.max(0, node.getInt(p + "fastestWin", 0)),
                Math.max(0, node.getInt(p + "streak", 0)),
                Math.max(0, node.getInt(p + "bestStreak", 0)));
    }

    private static String prefix(Family family) {
        return family.name().toLowerCase(Locale.ROOT) + ".";
    }
}
