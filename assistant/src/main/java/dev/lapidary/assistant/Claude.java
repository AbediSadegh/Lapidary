package dev.lapidary.assistant;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.CredentialResolutionException;
import com.anthropic.errors.InternalServerException;
import com.anthropic.errors.NoCredentialsException;
import com.anthropic.errors.NotFoundException;
import com.anthropic.errors.OverloadedException;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.ServiceUnavailableException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.helpers.BetaMessageAccumulator;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaRawMessageStreamEvent;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlockParam;
import com.anthropic.models.beta.messages.MessageCreateParams;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Claude, through the official Anthropic SDK. With an API key given, that key is used; without
 * one, the SDK's own sources are: the {@code ANTHROPIC_API_KEY} environment variable, or a
 * sign-in made with {@code ant auth login}.
 *
 * <p>Every request asks for an answer as one message. The role's instructions are cached, as they
 * repeat for every request. Where the model supports it, the API may answer with another model
 * when this one declines a request, rather than not at all.
 */
public final class Claude implements LanguageModel, AutoCloseable {

    /** Long enough for a thoughtful answer; a hung connection should not leave a player waiting. */
    private static final Duration TIMEOUT = Duration.ofMinutes(2);

    private final AnthropicClient client;
    private final ClaudeModel model;

    Claude(AnthropicClient client, ClaudeModel model) {
        this.client = Objects.requireNonNull(client);
        this.model = Objects.requireNonNull(model);
    }

    /**
     * Connects with an API key or, if it is empty, with the credentials the environment provides.
     * Nothing is sent until the first request.
     */
    public static Claude connect(Optional<String> apiKey, ClaudeModel model) {
        AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder().fromEnv().timeout(TIMEOUT);
        apiKey.map(String::strip).filter(key -> !key.isEmpty()).ifPresent(builder::apiKey);
        return new Claude(builder.build(), model);
    }

    public ClaudeModel model() {
        return model;
    }

    @Override
    public String answer(Prompt prompt, Consumer<String> onText) throws AssistantException {
        MessageCreateParams params = params(prompt);
        try {
            BetaMessage message = onText == null ? client.beta().messages().create(params) : stream(params, onText);
            if (message.stopReason().filter(BetaStopReason.REFUSAL::equals).isPresent()) {
                throw new AssistantException(AssistantException.Kind.DECLINED,
                        "Claude declined to answer that. Try asking another way.", null);
            }
            return message.content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(text -> text.text())
                    .collect(Collectors.joining())
                    .strip();
        } catch (RuntimeException e) {
            throw explain(e);
        }
    }

    /**
     * Checks that the credentials work and may use the chosen model, without asking it anything.
     *
     * @throws AssistantException if they do not
     */
    public void check() throws AssistantException {
        try {
            client.models().retrieve(model.id());
        } catch (RuntimeException e) {
            throw explain(e);
        }
    }

    @Override
    public void close() {
        client.close();
    }

    private MessageCreateParams params(Prompt prompt) {
        MessageCreateParams.Builder builder = MessageCreateParams.builder()
                .model(model.id())
                .maxTokens(prompt.maxTokens())
                .systemOfBetaTextBlockParams(List.of(BetaTextBlockParam.builder()
                        .text(prompt.instructions())
                        .cacheControl(BetaCacheControlEphemeral.builder().build())
                        .build()))
                .addUserMessage(prompt.request())
                .outputConfig(BetaOutputConfig.builder().effort(switch (prompt.effort()) {
                    case LOW -> BetaOutputConfig.Effort.LOW;
                    case MEDIUM -> BetaOutputConfig.Effort.MEDIUM;
                    case HIGH -> BetaOutputConfig.Effort.HIGH;
                }).build());
        if (model.refusalFallbacks()) {
            builder.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault();
        }
        return builder.build();
    }

    private BetaMessage stream(MessageCreateParams params, Consumer<String> onText) {
        BetaMessageAccumulator accumulator = BetaMessageAccumulator.create();
        try (StreamResponse<BetaRawMessageStreamEvent> stream = client.beta().messages().createStreaming(params)) {
            stream.stream()
                    .peek(accumulator::accumulate)
                    .flatMap(event -> event.contentBlockDelta().stream())
                    .flatMap(delta -> delta.delta().text().stream())
                    .forEach(text -> onText.accept(text.text()));
        }
        return accumulator.message();
    }

    /** An SDK failure as a reason the player can act on; most specific first. */
    private AssistantException explain(RuntimeException e) {
        return switch (e) {
            case NoCredentialsException ignored -> new AssistantException(AssistantException.Kind.NO_CREDENTIALS,
                    "No Claude API key: add one in Settings.", e);
            case CredentialResolutionException ignored -> new AssistantException(
                    AssistantException.Kind.NO_CREDENTIALS, "The Claude sign-in could not be read: " + e.getMessage(), e);
            case UnauthorizedException ignored -> new AssistantException(AssistantException.Kind.NOT_ALLOWED,
                    "Claude did not accept the API key. Check it in Settings.", e);
            case PermissionDeniedException ignored -> new AssistantException(AssistantException.Kind.NOT_ALLOWED,
                    "This API key may not use " + model.label() + ". Choose another model in Settings.", e);
            case NotFoundException ignored -> new AssistantException(AssistantException.Kind.NOT_ALLOWED,
                    model.label() + " is not available to this API key. Choose another model in Settings.", e);
            case RateLimitException ignored -> new AssistantException(AssistantException.Kind.BUSY,
                    "Too many requests to Claude just now. Try again in a minute.", e);
            case OverloadedException ignored -> busy(e);
            case ServiceUnavailableException ignored -> busy(e);
            case InternalServerException ignored -> busy(e);
            case BadRequestException ignored -> new AssistantException(AssistantException.Kind.FAILED,
                    "Claude could not take this request: " + e.getMessage(), e);
            case AnthropicServiceException service -> new AssistantException(AssistantException.Kind.FAILED,
                    "Claude answered with an error (HTTP " + service.statusCode() + ").", e);
            case AnthropicIoException ignored -> new AssistantException(AssistantException.Kind.OFFLINE,
                    "Could not reach Claude. Check the internet connection.", e);
            default -> new AssistantException(AssistantException.Kind.FAILED,
                    "Claude could not answer: " + (e.getMessage() == null ? e.toString() : e.getMessage()), e);
        };
    }

    private static AssistantException busy(RuntimeException e) {
        return new AssistantException(AssistantException.Kind.BUSY, "Claude is busy just now. Try again shortly.", e);
    }
}
