package dev.lapidary.assistant;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Claude, through the SDK, against a stand-in for the Messages API speaking its wire format. */
class ClaudeTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Prompt PROMPT = new Prompt("You are a coach.\nThe rules: …", "<position>…</position>\n"
            + "<task>What should I do?</task>", Prompt.Effort.MEDIUM, 8_000);

    private HttpServer api;
    private volatile int status;
    private volatile String contentType;
    private volatile String body;
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> sent = new AtomicReference<>();
    private final AtomicReference<String> key = new AtomicReference<>();
    private final AtomicReference<String> betas = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        api = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        api.createContext("/", exchange -> {
            path.set(exchange.getRequestURI().toString());
            sent.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            // The SDK sends the key as a bearer token; older releases used x-api-key.
            String bearer = exchange.getRequestHeaders().getFirst("Authorization");
            key.set(bearer != null ? bearer.replaceFirst("^Bearer ", "") : exchange.getRequestHeaders().getFirst("x-api-key"));
            betas.set(exchange.getRequestHeaders().getFirst("anthropic-beta"));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", contentType);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        api.start();
    }

    @AfterEach
    void stop() {
        api.stop(0);
    }

    private Claude claude(ClaudeModel model) {
        return new Claude(AnthropicOkHttpClient.builder()
                .apiKey("test-key")
                .baseUrl("http://localhost:" + api.getAddress().getPort())
                .maxRetries(0)
                .build(), model);
    }

    private void reply(int status, String body) {
        this.status = status;
        this.contentType = "application/json";
        this.body = body;
    }

    private static String message(String text, String stopReason) {
        return """
                {"id": "msg_01", "type": "message", "role": "assistant", "model": "claude-opus-5-5",
                 "content": [{"type": "text", "text": "%s"}], "stop_reason": "%s", "stop_sequence": null,
                 "usage": {"input_tokens": 1200, "output_tokens": 40}}""".formatted(text, stopReason);
    }

    @Test
    void aRequestCarriesTheModelTheCachedInstructionsTheEffortAndTheFallback() throws Exception {
        reply(200, message("Take the three rubies: Ruby Cathedral is close.", "end_turn"));
        try (Claude claude = claude(ClaudeModel.OPUS)) {
            assertEquals("Take the three rubies: Ruby Cathedral is close.", claude.answer(PROMPT, null));
        }
        assertTrue(path.get().startsWith("/v1/messages"), path.get());
        assertEquals("test-key", key.get());
        assertTrue(betas.get().contains("server-side-fallback-2026-07-01"), betas.get());
        JsonNode request = JSON.readTree(sent.get());
        assertEquals("claude-opus-5-5", request.get("model").asString());
        assertEquals(8_000, request.get("max_tokens").asLong());
        assertEquals(PROMPT.instructions(), request.get("system").get(0).get("text").asString());
        assertEquals("ephemeral", request.get("system").get(0).get("cache_control").get("type").asString(),
                "the instructions repeat for every request, so they are cached");
        assertEquals("user", request.get("messages").get(0).get("role").asString());
        assertTrue(request.get("messages").get(0).toString().contains("What should I do?"));
        assertEquals("medium", request.get("output_config").get("effort").asString());
        assertEquals("default", request.get("fallbacks").asString(), "another model may answer a declined request");
        assertFalse(request.has("thinking"), "the model decides how much to think");
    }

    @Test
    void haikuHasNoFallback() throws Exception {
        reply(200, message("Fine.", "end_turn"));
        try (Claude claude = claude(ClaudeModel.HAIKU)) {
            claude.answer(new Prompt("i", "r", Prompt.Effort.LOW, 4_000), null);
        }
        JsonNode request = JSON.readTree(sent.get());
        assertEquals("claude-haiku-5-5", request.get("model").asString());
        assertEquals("low", request.get("output_config").get("effort").asString());
        assertFalse(request.has("fallbacks"));
        assertTrue(betas.get() == null || !betas.get().contains("server-side-fallback"));
    }

    @Test
    void aStreamedAnswerArrivesPieceByPiece() throws Exception {
        status = 200;
        contentType = "text/event-stream";
        body = """
                event: message_start
                data: {"type":"message_start","message":{"id":"msg_02","type":"message","role":"assistant","model":"claude-opus-5-5","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":900,"output_tokens":1}}}

                event: content_block_start
                data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

                event: content_block_delta
                data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Reserve the "}}

                event: content_block_delta
                data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Onyx Crown Vault."}}

                event: content_block_stop
                data: {"type":"content_block_stop","index":0}

                event: message_delta
                data: {"type":"message_delta","delta":{"stop_reason":"end_turn","stop_sequence":null},"usage":{"output_tokens":12}}

                event: message_stop
                data: {"type":"message_stop"}

                """;
        List<String> pieces = new CopyOnWriteArrayList<>();
        try (Claude claude = claude(ClaudeModel.OPUS)) {
            assertEquals("Reserve the Onyx Crown Vault.", claude.answer(PROMPT, pieces::add));
        }
        assertEquals(List.of("Reserve the ", "Onyx Crown Vault."), pieces);
        assertTrue(JSON.readTree(sent.get()).get("stream").asBoolean());
    }

    @Test
    void aDeclinedRequestIsReportedAsSuch() {
        reply(200, message("", "refusal"));
        try (Claude claude = claude(ClaudeModel.OPUS)) {
            AssistantException e = assertThrows(AssistantException.class, () -> claude.answer(PROMPT, null));
            assertEquals(AssistantException.Kind.DECLINED, e.kind());
        }
    }

    @Test
    void failuresAreExplainedInWordsThePlayerCanActOn() {
        String error = """
                {"type": "error", "error": {"type": "%s", "message": "%s"}}""";
        try (Claude claude = claude(ClaudeModel.OPUS)) {
            reply(401, error.formatted("authentication_error", "invalid x-api-key"));
            AssistantException refused = assertThrows(AssistantException.class, () -> claude.answer(PROMPT, null));
            assertEquals(AssistantException.Kind.NOT_ALLOWED, refused.kind());
            assertTrue(refused.getMessage().contains("API key"), refused.getMessage());

            reply(429, error.formatted("rate_limit_error", "slow down"));
            assertEquals(AssistantException.Kind.BUSY,
                    assertThrows(AssistantException.class, () -> claude.answer(PROMPT, null)).kind());
            reply(529, error.formatted("overloaded_error", "overloaded"));
            assertEquals(AssistantException.Kind.BUSY,
                    assertThrows(AssistantException.class, () -> claude.answer(PROMPT, null)).kind());
            reply(404, error.formatted("not_found_error", "model not found"));
            assertEquals(AssistantException.Kind.NOT_ALLOWED,
                    assertThrows(AssistantException.class, () -> claude.answer(PROMPT, null)).kind());
        }
        api.stop(0);
        try (Claude claude = claude(ClaudeModel.OPUS)) {
            assertEquals(AssistantException.Kind.OFFLINE,
                    assertThrows(AssistantException.class, () -> claude.answer(PROMPT, null)).kind());
        }
    }

    @Test
    void checkingTheKeyAsksNothingOfTheModel() throws Exception {
        reply(200, """
                {"type": "model", "id": "claude-opus-5-5", "display_name": "Claude Opus 5.5",
                 "created_at": "2026-09-01T00:00:00Z"}""");
        try (Claude claude = claude(ClaudeModel.OPUS)) {
            claude.check();
        }
        assertEquals("/v1/models/claude-opus-5-5", path.get());
        reply(401, """
                {"type": "error", "error": {"type": "authentication_error", "message": "invalid x-api-key"}}""");
        try (Claude claude = claude(ClaudeModel.OPUS)) {
            assertEquals(AssistantException.Kind.NOT_ALLOWED, assertThrows(AssistantException.class, claude::check).kind());
        }
    }

    @Test
    void modelsAreKnownByTheirApiIds() {
        assertEquals(ClaudeModel.OPUS, ClaudeModel.DEFAULT);
        assertEquals(Optional.of(ClaudeModel.SONNET), ClaudeModel.byId("claude-sonnet-5-5"));
        assertEquals(Optional.empty(), ClaudeModel.byId("gpt-4"));
        assertTrue(ClaudeModel.OPUS.refusalFallbacks() && ClaudeModel.SONNET.refusalFallbacks());
        assertFalse(ClaudeModel.HAIKU.refusalFallbacks());
    }
}
