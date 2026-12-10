package dev.lapidary.assistant;

import dev.lapidary.session.GameMode;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Speaks to friends sharing one screen: who is ahead, how the last round went, and a report when
 * the game ends. It is everyone's analyst, so it sees only what every player sees and gives no one
 * private advice. One analyst serves one game; it remembers its last few answers.
 */
public final class Analyst {

    private static final long MAX_TOKENS = 8_000;

    private final LanguageModel model;
    private final String instructions;
    private final Conversation conversation = new Conversation();

    public Analyst(LanguageModel model, GameMode mode) {
        this.model = Objects.requireNonNull(model);
        this.instructions = Instructions.analyst(mode);
    }

    /** Who is ahead in the race, and why. */
    public String standings(Table table, Consumer<String> onText) throws AssistantException {
        return ask(table, "Who's ahead?", "Assess the race: who is ahead and why, counting points, each player's "
                + "engine of bonuses, the patrons or cities each is closest to, and the biggest threat on the "
                + "table. Be fair to every player.", onText);
    }

    /** What happened in the latest round. */
    public String reviewRound(Table table, Consumer<String> onText) throws AssistantException {
        String task = table.recent().isEmpty() ? "Nothing has been played yet. Say what each player should watch "
                + "for as the game opens, in general terms." : "Review the most recent round in the log: what each "
                + "player did and how it moved the race.";
        return ask(table, "Review the last round", task, onText);
    }

    /** The report of a finished game, for everyone at the table. */
    public String report(Table table, Consumer<String> onText) throws AssistantException {
        String task = table.isOver() ? "The game is over. Write its report for the whole table, in at most 220 "
                + "words: who won and how, the turns that decided it, and one thing each player did well."
                : "The game is not over yet. Give a short report of the game so far, in at most 160 words: the "
                        + "story of the race and what will decide it.";
        return ask(table, "Game report", task, onText);
    }

    /** Answers a question from the table, fairly to everyone. */
    public String ask(Table table, String question, Consumer<String> onText) throws AssistantException {
        String asked = question.strip();
        if (asked.isEmpty()) {
            throw new IllegalArgumentException("Ask something");
        }
        return ask(table, asked, "Someone at the table asks: " + asked + "\nAnswer it for everyone, about this game "
                + "and this position.", onText);
    }

    private String ask(Table table, String asked, String task, Consumer<String> onText) throws AssistantException {
        String request = Requests.compose(table.seenByEveryone(), List.of(), conversation.asSection(), task);
        String answer = model.answer(new Prompt(instructions, request, Prompt.Effort.MEDIUM, MAX_TOKENS), onText);
        conversation.remember(asked, answer);
        return answer;
    }
}
