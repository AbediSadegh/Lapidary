package dev.lapidary.server;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Settings under {@code lapidary.*} in {@code application.properties}, or the matching environment
 * variables such as {@code LAPIDARY_MAX_GAMES}.
 *
 * @param name            shown to players when they connect
 * @param maxGames        games the server holds at once; creating more is refused until some end
 * @param maxGamesPerClient games one address may have open at once, so no one client can fill the server
 * @param computerDelay   pause before a computer player moves, so people can follow the game
 * @param computerThreads threads for computer players' thinking; 0 means one per processor
 * @param joinTimeout     how long a new game waits for its first player before it is removed
 * @param idleTimeout     how long a game may go without a move or message before it is ended
 * @param finishedTimeout how long a finished game stays open for its players to look at
 * @param pingInterval    how often connections are checked, which also keeps proxies from closing them
 */
@ConfigurationProperties("lapidary")
public record LapidaryProperties(
        @DefaultValue("Lapidary server") String name,
        @DefaultValue("200") int maxGames,
        @DefaultValue("10") int maxGamesPerClient,
        @DefaultValue("700ms") Duration computerDelay,
        @DefaultValue("0") int computerThreads,
        @DefaultValue("2m") Duration joinTimeout,
        @DefaultValue("30m") Duration idleTimeout,
        @DefaultValue("10m") Duration finishedTimeout,
        @DefaultValue("30s") Duration pingInterval) {

    public LapidaryProperties {
        if (maxGames < 1) {
            throw new IllegalArgumentException("lapidary.max-games must be at least 1");
        }
        if (maxGamesPerClient < 1) {
            throw new IllegalArgumentException("lapidary.max-games-per-client must be at least 1");
        }
        if (computerThreads < 0) {
            throw new IllegalArgumentException("lapidary.computer-threads cannot be negative");
        }
    }

    /** Defaults, for tests and tools that build a registry without Spring. */
    public static LapidaryProperties defaults() {
        return new LapidaryProperties("Lapidary server", 200, 10, Duration.ofMillis(700), 0, Duration.ofMinutes(2),
                Duration.ofMinutes(30), Duration.ofMinutes(10), Duration.ofSeconds(30));
    }
}
