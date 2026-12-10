package dev.lapidary.assistant;

import dev.lapidary.session.GameMode;

import java.util.List;
import java.util.Objects;

/**
 * Gives an online game's live commentary: a line or two at its start, as it goes and at its end,
 * for every player. It sees only what every player sees. Answers are short and quick: it thinks
 * less than the coach or the analyst.
 */
public final class Commentator {

    /** When in the game a line is wanted. */
    public enum Moment { OPENING, PLAY, FINALE }

    /** Lines longer than this are cut: a log line, not a speech. */
    public static final int LONGEST = 320;

    private static final long MAX_TOKENS = 4_000;

    private final LanguageModel model;
    private final String instructions;

    public Commentator(LanguageModel model, GameMode mode) {
        this.model = Objects.requireNonNull(model);
        this.instructions = Instructions.commentator(mode);
    }

    /**
     * A line of commentary.
     *
     * @param earlierLines this game's previous lines, oldest first, so as not to repeat them
     */
    public String comment(Table table, Moment moment, List<String> earlierLines) throws AssistantException {
        String task = switch (moment) {
            case OPENING -> "The game has just begun. Welcome the players by name and set the scene, in at most two "
                    + "sentences.";
            case PLAY -> "Comment on the latest turns in the log, in one or two lively sentences of at most 40 "
                    + "words. Name the players, and mention the race when it matters.";
            case FINALE -> "The game is over. In two or three sentences, crown the winner and say how the game was "
                    + "won.";
        };
        String earlier = earlierLines.isEmpty() ? "" : "<your_earlier_lines>\n"
                + String.join("\n", earlierLines.subList(Math.max(0, earlierLines.size() - 6), earlierLines.size()))
                + "\n</your_earlier_lines>\n";
        String request = Requests.compose(table.seenByEveryone(), List.of(), earlier, task);
        return tidy(model.answer(new Prompt(instructions, request, Prompt.Effort.LOW, MAX_TOKENS), null));
    }

    /** One line for the log: no surrounding quotes or breaks, no longer than {@link #LONGEST}. */
    static String tidy(String line) {
        String text = line.strip().replaceAll("\\s+", " ");
        if (text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
            text = text.substring(1, text.length() - 1).strip();
        }
        if (text.length() > LONGEST) {
            int cut = text.lastIndexOf(' ', LONGEST - 1);
            text = text.substring(0, cut > LONGEST / 2 ? cut : LONGEST - 1) + "…";
        }
        return text;
    }
}
