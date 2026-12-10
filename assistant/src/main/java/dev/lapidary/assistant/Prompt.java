package dev.lapidary.assistant;

import java.util.Objects;

/**
 * One request to the model.
 *
 * @param instructions who the model is and the rules of the game: the same for every request of
 *                     a role in a game, so it is cached
 * @param request      the position and what is asked about it
 * @param effort       how hard to think
 * @param maxTokens    the most the answer, thinking included, may use
 */
public record Prompt(String instructions, String request, Effort effort, long maxTokens) {

    /** How hard the model thinks before it answers: more takes longer and costs more. */
    public enum Effort { LOW, MEDIUM, HIGH }

    public Prompt {
        Objects.requireNonNull(instructions);
        Objects.requireNonNull(request);
        Objects.requireNonNull(effort);
        if (maxTokens < 1) {
            throw new IllegalArgumentException("maxTokens must be positive");
        }
    }
}
