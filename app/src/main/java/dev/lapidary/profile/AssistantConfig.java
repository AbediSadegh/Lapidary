package dev.lapidary.profile;

import dev.lapidary.assistant.ClaudeModel;

import java.util.Objects;
import java.util.Optional;

/**
 * How the player has set up the Claude assistant. Immutable: change one with its {@code with…}
 * method.
 *
 * @param apiKey the player's Claude API key; empty to use {@code ANTHROPIC_API_KEY} or a sign-in
 *               made with {@code ant auth login}
 * @param model  the Claude model that answers
 * @param tips   whether the coach comments briefly on each of the player's turns
 */
public record AssistantConfig(String apiKey, ClaudeModel model, boolean tips) {

    public static final AssistantConfig DEFAULTS = new AssistantConfig("", ClaudeModel.DEFAULT, false);

    public AssistantConfig {
        apiKey = apiKey == null ? "" : apiKey.strip();
        Objects.requireNonNull(model);
    }

    /** The key, if the player gave one. */
    public Optional<String> key() {
        return apiKey.isEmpty() ? Optional.empty() : Optional.of(apiKey);
    }

    public AssistantConfig withApiKey(String value) {
        return new AssistantConfig(value, model, tips);
    }

    public AssistantConfig withModel(ClaudeModel value) {
        return new AssistantConfig(apiKey, value, tips);
    }

    public AssistantConfig withTips(boolean value) {
        return new AssistantConfig(apiKey, model, value);
    }

    /** Never shows the key, so it cannot end up in a log. */
    @Override
    public String toString() {
        return "AssistantConfig[apiKey=" + (apiKey.isEmpty() ? "none" : "set") + ", model=" + model + ", tips=" + tips
                + "]";
    }
}
