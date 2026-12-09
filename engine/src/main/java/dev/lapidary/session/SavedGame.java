package dev.lapidary.session;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.IllegalMoveException;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Properties;

/**
 * An unfinished game on this computer, stored as its deal (the game, the seats and the shuffle
 * seed) and the moves played. The rules are deterministic, so replaying the moves rebuilds the game
 * exactly, and a damaged or edited save is caught because its moves no longer replay.
 *
 * @param moves    every move so far, in the ruleset's text form
 * @param progress where the game stood, for showing in the menu
 */
public record SavedGame(GameMode mode, List<Seat> seats, long seed, List<String> moves, Instant savedAt,
                        String progress) {

    /** Identifies the file format; a save in another format is not loaded. */
    public static final String FORMAT = "lapidary-save-1";

    public SavedGame {
        Objects.requireNonNull(mode);
        seats = List.copyOf(seats);
        moves = List.copyOf(moves);
        Objects.requireNonNull(savedAt);
        Objects.requireNonNull(progress);
        if (seats.size() < mode.minPlayers() || seats.size() > mode.maxPlayers()) {
            throw new IllegalArgumentException("Wrong number of seats for " + mode.describe());
        }
        for (Seat seat : seats) {
            if (seat.kind() == SeatKind.REMOTE) {
                throw new IllegalArgumentException("Network seats cannot be saved");
            }
            if (seat.name().isBlank()) {
                throw new IllegalArgumentException("A seat has no name");
            }
        }
        for (String move : moves) {
            if (move.isEmpty() || move.chars().anyMatch(Character::isWhitespace)) {
                throw new IllegalArgumentException("Malformed move: " + move);
            }
        }
    }

    /** The current position of a local game. */
    public static <S, M> SavedGame of(LocalSession<S, M> session) {
        Ruleset<S, M> ruleset = session.ruleset();
        List<String> encoded = session.moves().stream().map(ruleset::encode).toList();
        return new SavedGame(ruleset.mode(), session.seats(), session.seed(), encoded, Instant.now(),
                ruleset.progress(session.state()));
    }

    /**
     * Rebuilds the game by replaying its moves. The session is not started yet.
     *
     * @throws IllegalArgumentException if the moves are not legal for this deal
     */
    public LocalSession<?, ?> restore(Duration aiDelay) {
        return replay(Rulesets.of(mode), aiDelay);
    }

    private <S, M> LocalSession<S, M> replay(Ruleset<S, M> ruleset, Duration aiDelay) {
        List<M> decoded = new ArrayList<>();
        for (String move : moves) {
            decoded.add(ruleset.decode(move));
        }
        try {
            return LocalSession.resume(ruleset, seats, seed, decoded, aiDelay);
        } catch (IllegalMoveException e) {
            throw new IllegalArgumentException("The saved moves do not replay: " + e.getMessage(), e);
        }
    }

    /** One line for the menu, such as "Lapidary · Round 9 · Ada, Beryl, Citrine". */
    public String describe() {
        return mode.describe() + " · " + progress + " · " + String.join(", ", seats.stream().map(Seat::name).toList());
    }

    /** The text stored on disk: Java properties, so any characters in names survive. */
    public String encode() {
        Properties p = new Properties();
        p.setProperty("format", FORMAT);
        p.setProperty("mode", mode.encode());
        p.setProperty("seed", Long.toString(seed));
        p.setProperty("savedAt", savedAt.toString());
        p.setProperty("progress", progress);
        p.setProperty("seats", Integer.toString(seats.size()));
        for (int i = 0; i < seats.size(); i++) {
            Seat seat = seats.get(i);
            p.setProperty("seat." + i + ".name", seat.name());
            p.setProperty("seat." + i + ".kind", seat.kind().name());
            p.setProperty("seat." + i + ".difficulty", seat.difficulty().name());
        }
        p.setProperty("moves", String.join(" ", moves));
        StringWriter out = new StringWriter();
        try {
            p.store(out, "Lapidary: an unfinished game");
        } catch (IOException e) {
            throw new UncheckedIOException(e); // a StringWriter does not fail
        }
        return out.toString();
    }

    /** @throws IllegalArgumentException if the text is not a save this version understands */
    public static SavedGame decode(String text) {
        Properties p = new Properties();
        try {
            p.load(new StringReader(text));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (!FORMAT.equals(p.getProperty("format"))) {
            throw new IllegalArgumentException("Not a saved game of this version");
        }
        try {
            int count = Integer.parseInt(required(p, "seats"));
            List<Seat> seats = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                seats.add(new Seat(required(p, "seat." + i + ".name"),
                        SeatKind.valueOf(required(p, "seat." + i + ".kind")),
                        Difficulty.valueOf(required(p, "seat." + i + ".difficulty"))));
            }
            String moveText = p.getProperty("moves", "").strip();
            List<String> moves = moveText.isEmpty() ? List.of() : Arrays.asList(moveText.split(" +"));
            return new SavedGame(GameMode.decode(required(p, "mode")), seats, Long.parseLong(required(p, "seed")),
                    moves, Instant.parse(required(p, "savedAt")), p.getProperty("progress", ""));
        } catch (NumberFormatException | DateTimeParseException e) {
            throw new IllegalArgumentException("Damaged saved game: " + e.getMessage(), e);
        }
    }

    private static String required(Properties p, String key) {
        String value = p.getProperty(key);
        if (value == null) {
            throw new IllegalArgumentException("Damaged saved game: " + key + " is missing");
        }
        return value;
    }
}
