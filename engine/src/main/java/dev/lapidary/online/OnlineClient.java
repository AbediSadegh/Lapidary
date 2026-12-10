package dev.lapidary.online;

import dev.lapidary.net.NetworkClient;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Talks to an online Lapidary server: asks what games it has, creates games and joins them.
 * Thread-safe; every method blocks, so call it off the user interface thread.
 */
public final class OnlineClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    /** What a game code can be, once normalised; anything else cannot name a game. */
    private static final Pattern GAME_CODE = Pattern.compile("[A-Z0-9]{1,16}");

    private final ServerAddress address;
    private final HttpClient http;
    private final JsonMapper json = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES) // newer servers may say more
            // Enums by name ("HARD"), as the server writes them, not by their display text.
            .disable(EnumFeature.READ_ENUMS_USING_TO_STRING, EnumFeature.WRITE_ENUMS_USING_TO_STRING)
            .build();

    public OnlineClient(ServerAddress address) {
        this.address = Objects.requireNonNull(address);
        this.http = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public ServerAddress address() {
        return address;
    }

    public ServerInfo info() throws IOException {
        return read(get("info"), new TypeReference<>() { });
    }

    /** The games in the server's public list. */
    public List<GameSummary> games() throws IOException {
        return read(get("games"), new TypeReference<>() { });
    }

    /**
     * Finds a game by its code, listed or not.
     *
     * @throws OnlineException with status 404 if there is no such game
     */
    public GameSummary game(String code) throws IOException {
        return read(get("games/" + URLEncoder.encode(normalise(code), StandardCharsets.UTF_8)), new TypeReference<>() { });
    }

    /** Creates a game; join it next with {@link #join}. */
    public GameSummary create(NewGame request) throws IOException {
        HttpRequest post = request("games")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(request)))
                .build();
        return read(post, new TypeReference<>() { });
    }

    /**
     * Joins a game over a WebSocket; from here on it behaves exactly like a LAN game.
     *
     * @throws OnlineException with status 400 if the code cannot be a game code
     */
    public NetworkClient join(String code, String playerName, NetworkClient.Listener listener) throws IOException {
        return NetworkClient.connect(http, address.play(checkedCode(code)), playerName, listener);
    }

    /**
     * Takes back a seat in a running game after losing the connection, with the token the server
     * gave on joining; see {@link NetworkClient#rejoin}.
     *
     * @throws OnlineException with status 400 if the code cannot be a game code
     */
    public NetworkClient rejoin(String code, String token, NetworkClient.Listener listener) throws IOException {
        return NetworkClient.rejoin(http, address.play(checkedCode(code)), token, listener);
    }

    private static String checkedCode(String code) throws OnlineException {
        String normalised = normalise(code);
        if (!GAME_CODE.matcher(normalised).matches()) {
            throw new OnlineException(400, "A game code has only letters and digits, like K7MP2Q.");
        }
        return normalised;
    }

    /** Codes are shown in capitals and typed any way. */
    public static String normalise(String code) {
        return code.strip().toUpperCase(Locale.ROOT);
    }

    private HttpRequest get(String path) {
        return request(path).GET().build();
    }

    private HttpRequest.Builder request(String path) {
        URI uri = address.api(path);
        return HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json")
                .header("User-Agent", "Lapidary");
    }

    private <T> T read(HttpRequest request, TypeReference<T> type) throws IOException {
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Interrupted while talking to the server");
        } catch (HttpConnectTimeoutException | ConnectException e) {
            throw new IOException("Could not reach " + address + ". Check the address and that the server is running.", e);
        } catch (HttpTimeoutException e) {
            throw new IOException(address + " did not answer in time.", e);
        }
        if (response.statusCode() / 100 != 2) {
            throw new OnlineException(response.statusCode(), problem(response));
        }
        try {
            return json.readValue(response.body(), type);
        } catch (JacksonException e) {
            throw new IOException(address + " does not look like a Lapidary server.", e);
        }
    }

    /** The server's explanation from an RFC 9457 problem response, or a plain description. */
    private String problem(HttpResponse<String> response) {
        try {
            JsonNode body = json.readTree(response.body());
            JsonNode detail = body.get("detail");
            if (detail != null && detail.isString() && !detail.asString().isBlank()) {
                return detail.asString();
            }
        } catch (JacksonException e) {
            // not JSON: fall through
        }
        return switch (response.statusCode()) {
            case 404 -> address + " does not look like a Lapidary server, or that game does not exist.";
            case 503 -> "The server is busy. Try again later.";
            default -> "The server answered with an error (HTTP " + response.statusCode() + ").";
        };
    }
}
