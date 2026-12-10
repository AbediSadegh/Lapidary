package dev.lapidary.assistant;

import java.util.function.Consumer;

/** Answers prompts: {@link Claude} in the game, a stand-in in tests. */
@FunctionalInterface
public interface LanguageModel {

    /**
     * Answers a prompt.
     *
     * @param onText receives the answer as it is written, piece by piece; null to wait for the whole
     * @return the whole answer
     * @throws AssistantException if no answer can be had, with a message for the player
     */
    String answer(Prompt prompt, Consumer<String> onText) throws AssistantException;
}
