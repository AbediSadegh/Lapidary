package dev.lapidary.server.commentary;

import dev.lapidary.assistant.ClaudeModel;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Settings under {@code lapidary.commentary.*}: live commentary on online games, written by Claude.
 * It is offered when the server has a Claude API key, either {@code lapidary.commentary.api-key}
 * (the {@code LAPIDARY_COMMENTARY_API_KEY} environment variable) or {@code ANTHROPIC_API_KEY}; each
 * game still asks for it when it is created.
 *
 * @param enabled     turns commentary off even when a key is present
 * @param apiKey      the Claude API key; empty to use {@code ANTHROPIC_API_KEY}
 * @param model       the Claude model, by its API id
 * @param maxLines    the most lines in one game, which bounds what a game costs
 * @param minInterval the least time between two lines, so the log is not flooded
 */
@ConfigurationProperties("lapidary.commentary")
public record CommentaryProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("") String apiKey,
        @DefaultValue("claude-opus-5-5") String model,
        @DefaultValue("40") int maxLines,
        @DefaultValue("8s") Duration minInterval) {

    public CommentaryProperties {
        apiKey = apiKey == null ? "" : apiKey.strip();
        if (ClaudeModel.byId(model).isEmpty()) {
            throw new IllegalArgumentException("lapidary.commentary.model must be one of " + Arrays.stream(
                    ClaudeModel.values()).map(ClaudeModel::id).collect(Collectors.joining(", ")));
        }
        if (maxLines < 2) {
            throw new IllegalArgumentException("lapidary.commentary.max-lines must be at least 2");
        }
        if (minInterval.isNegative()) {
            throw new IllegalArgumentException("lapidary.commentary.min-interval cannot be negative");
        }
    }

    /** Defaults, for tests. */
    public static CommentaryProperties defaults() {
        return new CommentaryProperties(true, "", ClaudeModel.DEFAULT.id(), 40, Duration.ofSeconds(8));
    }

    public ClaudeModel claudeModel() {
        return ClaudeModel.byId(model).orElseThrow();
    }
}
