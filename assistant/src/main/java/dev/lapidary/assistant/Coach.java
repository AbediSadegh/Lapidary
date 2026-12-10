package dev.lapidary.assistant;

import dev.lapidary.session.GameMode;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Teaches one person playing the computer. It sees the game from the player's seat, their own
 * face-down cards included, and grounds its recommendations in the strongest computer player's
 * best options. One coach serves one game; it remembers its last few answers.
 */
public final class Coach {

    private static final long MAX_TOKENS = 8_000;
    private static final int OPTIONS = 3;

    private final LanguageModel model;
    private final String instructions;
    private final Conversation conversation = new Conversation();

    public Coach(LanguageModel model, GameMode mode) {
        this.model = Objects.requireNonNull(model);
        this.instructions = Instructions.coach(mode);
    }

    /** What to do now, or, on another player's turn, what to plan for. */
    public String suggest(Table table, Consumer<String> onText) throws AssistantException {
        String task;
        if (table.isOver()) {
            task = "The game is over. In a few sentences, say what decided it for the player and one thing to "
                    + "try in the next game.";
        } else if (yourTurn(table)) {
            task = "It is the player's turn. Recommend one move and explain why in two to four sentences: what it "
                    + "builds toward (cards, patrons, cities) and what it guards against. Mention one alternative "
                    + "in a sentence.";
        } else {
            task = "It is " + table.name(table.current()) + "'s turn, not the player's. Say what the player should "
                    + "plan for their next turn, and what to watch in the opponents' play.";
        }
        return ask(table, "What should I do?", task, options(table), onText);
    }

    /** What the latest turn did and why it matters. */
    public String explainLastTurn(Table table, Consumer<String> onText) throws AssistantException {
        String task = table.recent().isEmpty()
                ? "Nothing has been played yet. Say what the player should look for on their first turn."
                : "Explain the most recent turn in the log: what that player did, the likely reason, and what it "
                        + "changes for the player you coach.";
        return ask(table, "Explain the last turn", task, List.of(), onText);
    }

    /** One rule or idea of strategy that helps in this very position. */
    public String teach(Table table, Consumer<String> onText) throws AssistantException {
        return ask(table, "Teach me something", "Teach one idea that would help a beginner in this exact position: "
                + "a rule they may have missed or a point of strategy, with an example from the cards on the "
                + "table. Pick something you have not covered in your earlier answers.", List.of(), onText);
    }

    /** Answers the player's own question about this game. */
    public String ask(Table table, String question, Consumer<String> onText) throws AssistantException {
        String asked = question.strip();
        if (asked.isEmpty()) {
            throw new IllegalArgumentException("Ask something");
        }
        return ask(table, asked, "The player asks: " + asked + "\nAnswer it about this game and this position.",
                options(table), onText);
    }

    /**
     * One sentence on the move the player has just made, for players who asked for tips as they play.
     * Quick and short: it thinks less than the other answers.
     */
    public String tip(Table table) throws AssistantException {
        String request = Requests.compose(table, List.of(), "", "The player has just made the most recent move in "
                + "the log. In one sentence of at most 30 words, say what was good about it or what they missed.");
        return model.answer(new Prompt(instructions, request, Prompt.Effort.LOW, MAX_TOKENS), null);
    }

    private static boolean yourTurn(Table table) {
        return !table.isOver() && table.current() == table.viewer();
    }

    private static List<String> options(Table table) {
        return yourTurn(table) ? EngineAdvice.options(table.state(), OPTIONS) : List.of();
    }

    private String ask(Table table, String asked, String task, List<String> options, Consumer<String> onText)
            throws AssistantException {
        String request = Requests.compose(table, options, conversation.asSection(), task);
        String answer = model.answer(new Prompt(instructions, request, Prompt.Effort.MEDIUM, MAX_TOKENS), onText);
        conversation.remember(asked, answer);
        return answer;
    }
}
