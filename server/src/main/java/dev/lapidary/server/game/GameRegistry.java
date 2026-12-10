package dev.lapidary.server.game;

import dev.lapidary.online.GameSummary;
import dev.lapidary.online.NewGame;
import dev.lapidary.server.LapidaryProperties;
import dev.lapidary.server.commentary.Commentary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Every game on the server, by code. Creates games, finds them for players, and removes them once
 * they have ended. Computer players of all games share one pool of threads.
 */
@Service
public final class GameRegistry implements DisposableBean {

    private static final Logger LOG = LoggerFactory.getLogger(GameRegistry.class);
    /** Letters and digits that cannot be mistaken for one another when read aloud or typed. */
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 6;

    private final LapidaryProperties properties;
    private final Clock clock;
    private final GameRoom.Timeouts timeouts;
    private final ScheduledExecutorService computers;
    private final Map<String, GameRoom> rooms = new ConcurrentHashMap<>();
    /** Who created each game, by code: the client's address. */
    private final Map<String, String> creators = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    private final Commentary commentary;

    /** A registry whose games have no commentary. */
    public GameRegistry(LapidaryProperties properties, Clock clock) {
        this(properties, clock, Commentary.none(clock));
    }

    @Autowired
    public GameRegistry(LapidaryProperties properties, Clock clock, Commentary commentary) {
        this.commentary = commentary;
        this.properties = properties;
        this.clock = clock;
        this.timeouts = new GameRoom.Timeouts(properties.joinTimeout(), properties.idleTimeout(),
                properties.finishedTimeout());
        int threads = properties.computerThreads() > 0 ? properties.computerThreads()
                : Runtime.getRuntime().availableProcessors();
        this.computers = Executors.newScheduledThreadPool(threads,
                Thread.ofPlatform().name("lapidary-computer-", 1).daemon(true).factory());
    }

    /**
     * Creates a game that waits for its players.
     *
     * @param creator the address of the client asking, to limit how many games one client holds
     * @throws IllegalArgumentException if the request is not a playable game
     * @throws ServerFullException      if the server holds as many games as it may
     * @throws TooManyGamesException    if this client already has as many games open as it may
     */
    public GameSummary create(NewGame request, String creator) {
        GameRoom room;
        synchronized (rooms) {
            if (rooms.size() >= properties.maxGames()) {
                throw new ServerFullException();
            }
            long open = creators.entrySet().stream()
                    .filter(entry -> entry.getValue().equals(creator))
                    .map(entry -> rooms.get(entry.getKey()))
                    .filter(game -> game != null && !game.isClosed())
                    .count();
            if (open >= properties.maxGamesPerClient()) {
                throw new TooManyGamesException(properties.maxGamesPerClient());
            }
            room = GameRoom.create(newCode(), request, properties.computerDelay(), computers, clock, commentary);
            rooms.put(room.code(), room);
            creators.put(room.code(), creator);
        }
        LOG.info("Game {} created: {}", room.code(), room.summary().mode());
        return room.summary();
    }

    /** The games in the public list: those waiting for players first, the newest first. */
    public List<GameSummary> listed() {
        return rooms.values().stream()
                .filter(room -> room.listed() && !room.isClosed())
                .sorted(Comparator.comparing((GameRoom room) -> room.status())
                        .thenComparing(GameRoom::created, Comparator.reverseOrder()))
                .map(GameRoom::summary)
                .toList();
    }

    /** A game by its code, typed in any case; listed or not. */
    public Optional<GameRoom> find(String code) {
        GameRoom room = code == null ? null : rooms.get(code.strip().toUpperCase(Locale.ROOT));
        return room == null || room.isClosed() ? Optional.empty() : Optional.of(room);
    }

    /** @throws GameNotFoundException if there is no such game */
    public GameSummary summary(String code) {
        return find(code).map(GameRoom::summary).orElseThrow(() -> new GameNotFoundException(code));
    }

    public int games() {
        return rooms.size();
    }

    public int people() {
        return rooms.values().stream().mapToInt(GameRoom::people).sum();
    }

    /** Removes games that have ended, timed out, or that everyone has left. */
    @Scheduled(fixedDelay = 15, timeUnit = TimeUnit.SECONDS)
    public void sweep() {
        var now = clock.instant();
        rooms.values().removeIf(room -> {
            boolean gone = room.expire(now, timeouts);
            if (gone) {
                creators.remove(room.code());
                LOG.info("Game {} removed", room.code());
            }
            return gone;
        });
    }

    /** Tells every player the server is stopping. */
    @Override
    public void destroy() {
        rooms.values().forEach(room -> room.close("The server is shutting down."));
        rooms.clear();
        creators.clear();
        computers.shutdownNow();
    }

    private String newCode() {
        while (true) {
            StringBuilder code = new StringBuilder(CODE_LENGTH);
            for (int i = 0; i < CODE_LENGTH; i++) {
                code.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
            }
            String candidate = code.toString();
            if (!rooms.containsKey(candidate)) {
                return candidate;
            }
        }
    }
}
