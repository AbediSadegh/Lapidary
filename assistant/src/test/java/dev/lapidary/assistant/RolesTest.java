package dev.lapidary.assistant;

import dev.lapidary.ai.AiPlayer;
import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Rules;
import dev.lapidary.core.Turn;
import dev.lapidary.duel.DuelState;
import dev.lapidary.session.GameMode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What each role asks the model, with a stand-in model that records the prompts. */
class RolesTest {

    /** Answers with a fixed text, handing it over in two pieces when asked to stream. */
    private static final class Recorder implements LanguageModel {
        final List<Prompt> prompts = new ArrayList<>();
        final List<Boolean> streamed = new ArrayList<>();
        String answer = "Take the rubies.";

        @Override
        public String answer(Prompt prompt, Consumer<String> onText) {
            prompts.add(prompt);
            streamed.add(onText != null);
            if (onText != null) {
                onText.accept(answer.substring(0, answer.length() / 2));
                onText.accept(answer.substring(answer.length() / 2));
            }
            return answer;
        }

        Prompt last() {
            return prompts.getLast();
        }
    }

    private static final List<String> SEATS = List.of("you", "the computer (Hard)");

    /** Ada to play; Bo has a face-down card, Ada has one too. */
    private static GameState position() {
        GameState state = GameState.newGame(List.of("Ada", "Bo"), 4);
        state = Rules.apply(state, Turn.of(new ReserveFromDeck(1, false, 0)));
        return Rules.apply(state, Turn.of(new ReserveFromDeck(3, false, 0)));
    }

    private static Table table(Object state, int viewer, List<String> recent) {
        GameMode mode = state instanceof DuelState ? GameMode.DUEL : GameMode.CLASSIC;
        return new Table(mode, state, viewer, SEATS, recent);
    }

    @Test
    void theCoachRecommendsFromTheEngineOnThePlayersTurn() throws Exception {
        Recorder model = new Recorder();
        Coach coach = new Coach(model, GameMode.CLASSIC);
        GameState state = position();
        List<String> pieces = new ArrayList<>();
        assertEquals("Take the rubies.", coach.suggest(table(state, 0, List.of("Ada reserved…", "Bo reserved…")),
                pieces::add));
        assertEquals(2, pieces.size(), "streamed to the screen");

        Prompt prompt = model.last();
        assertTrue(prompt.instructions().contains("You are the coach"));
        assertTrue(prompt.instructions().contains("<rules>"), "with the game's own rules");
        assertEquals(Prompt.Effort.MEDIUM, prompt.effort());
        assertTrue(prompt.request().contains("<engine_options>"), prompt.request());
        assertTrue(prompt.request().contains("Option 1 (the strongest)"));
        assertTrue(prompt.request().contains("Option 3"));
        assertTrue(prompt.request().contains("It is the player's turn"));
        assertTrue(prompt.request().contains("- Bo reserved…"), "the recent turns");
        assertTrue(prompt.request().contains(state.player(0).reserved().getFirst().card().name()),
                "the coach sees the player's own face-down card");
        assertFalse(prompt.request().contains(state.player(1).reserved().getFirst().card().name()),
                "but not the opponent's");
    }

    @Test
    void onAnotherPlayersTurnTheCoachHelpsThePlayerPlanInstead() throws Exception {
        Recorder model = new Recorder();
        GameState state = position();
        state = Rules.apply(state, new AiPlayer(Difficulty.NORMAL, 1).chooseTurn(state)); // Bo to play
        new Coach(model, GameMode.CLASSIC).suggest(table(state, 0, List.of()), null);
        assertFalse(model.last().request().contains("<engine_options>"));
        assertTrue(model.last().request().contains("It is Bo's turn"));
    }

    @Test
    void theCoachRemembersItsLatestAnswersAndAnswersQuestions() throws Exception {
        Recorder model = new Recorder();
        Coach coach = new Coach(model, GameMode.CLASSIC);
        Table table = table(position(), 0, List.of());
        coach.suggest(table, null);
        model.answer = "Patrons give 3 points each.";
        coach.teach(table, null);
        coach.ask(table, "  Should I reserve the Onyx Crown Vault?  ", null);
        String request = model.last().request();
        assertTrue(request.contains("<earlier_in_this_game>"), request);
        assertTrue(request.contains("Asked: What should I do?\nYou answered: Take the rubies."));
        assertTrue(request.contains("Asked: Teach me something"));
        assertTrue(request.contains("The player asks: Should I reserve the Onyx Crown Vault?"));
        assertThrows(IllegalArgumentException.class, () -> coach.ask(table, "   ", null));
    }

    @Test
    void tipsAreQuickAndShort() throws Exception {
        Recorder model = new Recorder();
        new Coach(model, GameMode.CLASSIC).tip(table(position(), 0, List.of("Ada took three gems.")));
        assertEquals(Prompt.Effort.LOW, model.last().effort());
        assertFalse(model.streamed.getLast());
        assertTrue(model.last().request().contains("at most 30 words"));
    }

    @Test
    void theAnalystSeesOnlyWhatEveryoneSeesAndSpeaksToTheTable() throws Exception {
        Recorder model = new Recorder();
        Analyst analyst = new Analyst(model, GameMode.CLASSIC);
        GameState state = position();
        analyst.standings(table(state, 0, List.of()), null);
        Prompt prompt = model.last();
        assertTrue(prompt.instructions().contains("You are the analyst"));
        assertFalse(prompt.request().contains(state.player(0).reserved().getFirst().card().name()),
                "even the screen's current player's face-down card is hidden: everyone is watching");
        assertFalse(prompt.request().contains("<engine_options>"), "no private advice");
        assertTrue(prompt.request().contains("Be fair to every player"));

        analyst.reviewRound(table(state, 0, List.of("Ada reserved…")), null);
        assertTrue(model.last().request().contains("most recent round"));
        analyst.report(table(state, 0, List.of()), null);
        assertTrue(model.last().request().contains("game so far"), "not over yet");
        analyst.ask(table(state, 0, List.of()), "Who wins the patron race?", null);
        assertTrue(model.last().request().contains("Someone at the table asks: Who wins the patron race?"));
    }

    @Test
    void theCommentatorIsBriefAndDoesNotRepeatItself() throws Exception {
        Recorder model = new Recorder();
        model.answer = "  \"Ada opens with a daring reserve!\"\n";
        Commentator commentator = new Commentator(model, GameMode.CLASSIC);
        String line = commentator.comment(table(position(), 0, List.of()), Commentator.Moment.PLAY,
                List.of("Welcome to the table, Ada and Bo!"));
        assertEquals("Ada opens with a daring reserve!", line);
        Prompt prompt = model.last();
        assertEquals(Prompt.Effort.LOW, prompt.effort());
        assertFalse(model.streamed.getLast(), "a whole line, not a stream");
        assertTrue(prompt.instructions().contains("live commentator"));
        assertTrue(prompt.request().contains("<your_earlier_lines>\nWelcome to the table, Ada and Bo!"));
        assertFalse(prompt.request().contains(position().player(0).reserved().getFirst().card().name()));

        commentator.comment(table(position(), 0, List.of()), Commentator.Moment.OPENING, List.of());
        assertTrue(model.last().request().contains("just begun"));
        assertFalse(model.last().request().contains("<your_earlier_lines>"));
    }

    @Test
    void commentaryIsOneTidyLine() {
        assertEquals("Bold play.", Commentator.tidy("  \"Bold   play.\"\n"));
        String cut = Commentator.tidy("word ".repeat(200));
        assertTrue(cut.length() <= Commentator.LONGEST, cut);
        assertTrue(cut.endsWith("…"));
    }

    @Test
    void theEngineAdvisesBothGamesUntilTheyEnd() {
        assertEquals(2, EngineAdvice.options(position(), 2).size());
        List<String> duel = EngineAdvice.options(DuelState.newGame(List.of("Ada", "Bo"), 2, false), 3);
        assertEquals(1, duel.size());
        assertTrue(duel.getFirst().startsWith("The strongest next step: "), duel.getFirst());
        assertNotNull(EngineAdvice.options("not a game", 1));
        assertTrue(EngineAdvice.options("not a game", 1).isEmpty());
    }
}
