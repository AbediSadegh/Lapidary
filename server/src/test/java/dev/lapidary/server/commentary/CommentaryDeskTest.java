package dev.lapidary.server.commentary;

import dev.lapidary.ai.AiPlayer;
import dev.lapidary.ai.Difficulty;
import dev.lapidary.assistant.AssistantException;
import dev.lapidary.assistant.LanguageModel;
import dev.lapidary.assistant.Prompt;
import dev.lapidary.assistant.Table;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Rules;
import dev.lapidary.session.GameMode;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommentaryDeskTest {

    /** A clock the test moves by hand. */
    private static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-12-01T10:00:00Z");

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    /** Numbers its lines; fails while told to. */
    private static final class Writer implements LanguageModel {
        final List<Prompt> prompts = new ArrayList<>();
        int failing;

        @Override
        public String answer(Prompt prompt, Consumer<String> onText) throws AssistantException {
            prompts.add(prompt);
            if (failing > 0) {
                failing--;
                throw new AssistantException(AssistantException.Kind.BUSY, "Claude is busy", null);
            }
            return "Line " + prompts.size() + ".";
        }
    }

    private final TestClock clock = new TestClock();
    private final Writer writer = new Writer();
    private final List<String> said = new ArrayList<>();

    private CommentaryDesk desk(int maxLines, java.util.concurrent.Executor writers) {
        CommentaryProperties settings = new CommentaryProperties(true, "", "claude-opus-5-5", maxLines,
                Duration.ofSeconds(8));
        return new Commentary(writer, settings, clock, writers).open(GameMode.CLASSIC, said::add);
    }

    private static Table table(GameState state) {
        return new Table(GameMode.CLASSIC, state, Table.EVERYONE, List.of("a person online", "the computer (Easy)"),
                List.of());
    }

    private static GameState fresh() {
        return GameState.newGame(List.of("Ada", "Bo"), 3);
    }

    private static GameState finished() {
        GameState state = fresh();
        for (int turn = 0; !state.isGameOver(); turn++) {
            state = Rules.apply(state, new AiPlayer(Difficulty.NORMAL, turn).chooseTurn(state));
        }
        return state;
    }

    @Test
    void theGameIsOpenedAndThenCommentedOnAtAMeasuredPace() {
        CommentaryDesk desk = desk(40, Runnable::run);
        desk.started(table(fresh()));
        assertEquals(List.of("Line 1."), said);
        assertTrue(writer.prompts.getLast().request().contains("just begun"));

        desk.played(table(fresh()), true);
        assertEquals(1, said.size(), "too soon after the opening");
        clock.advance(Duration.ofSeconds(9));
        desk.played(table(fresh()), false);
        assertEquals(1, said.size(), "not a moment worth a line");
        desk.played(table(fresh()), true);
        assertEquals(List.of("Line 1.", "Line 2."), said);
        assertTrue(writer.prompts.getLast().request().contains("<your_earlier_lines>\nLine 1."),
                "it hears what it said before");
        assertEquals(said, desk.lines());
    }

    @Test
    void theLastLineIsKeptForTheEnd() {
        CommentaryDesk desk = desk(3, Runnable::run);
        desk.started(table(fresh()));
        for (int i = 0; i < 5; i++) {
            clock.advance(Duration.ofSeconds(9));
            desk.played(table(fresh()), true);
        }
        assertEquals(2, said.size(), "one line is kept back for the finale");
        desk.played(table(finished()), false);
        assertEquals(3, said.size());
        assertTrue(writer.prompts.getLast().request().contains("The game is over"));
        clock.advance(Duration.ofSeconds(9));
        desk.played(table(finished()), true);
        assertEquals(3, said.size(), "nothing more after the last line");
    }

    @Test
    void theFinaleWaitsForALineBeingWritten() {
        List<Runnable> queued = new ArrayList<>();
        CommentaryDesk desk = desk(40, queued::add);
        desk.started(table(fresh()));
        assertEquals(1, queued.size(), "the opening is being written");
        desk.played(table(finished()), false);
        assertEquals(1, queued.size(), "the finale waits");
        queued.removeFirst().run();
        assertEquals(List.of("Line 1."), said);
        assertEquals(1, queued.size(), "and is written next");
        queued.removeFirst().run();
        assertEquals(2, said.size());
        assertTrue(writer.prompts.getLast().request().contains("The game is over"));
    }

    @Test
    void afterThreeFailuresInARowTheDeskStops() {
        CommentaryDesk desk = desk(40, Runnable::run);
        writer.failing = 3;
        desk.started(table(fresh()));
        for (int i = 0; i < 4; i++) {
            clock.advance(Duration.ofSeconds(9));
            desk.played(table(fresh()), true);
        }
        assertEquals(3, writer.prompts.size(), "it gave up after the third failure");
        assertTrue(said.isEmpty());
    }

    @Test
    void aClosedDeskSaysNothing() {
        CommentaryDesk desk = desk(40, Runnable::run);
        desk.close();
        desk.started(table(fresh()));
        desk.played(table(finished()), true);
        assertTrue(said.isEmpty());
    }

    @Test
    void withoutAKeyThereIsNoCommentary() {
        Commentary none = Commentary.none(clock);
        assertFalse(none.available());
        assertThrows(IllegalStateException.class, () -> none.open(GameMode.CLASSIC, said::add));
        assertThrows(IllegalArgumentException.class, () -> new CommentaryProperties(true, "", "gpt-4", 40,
                Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new CommentaryProperties(true, "", "claude-opus-5-5", 1,
                Duration.ZERO));
    }
}
