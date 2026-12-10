package dev.lapidary.update;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Finds the newest published release of the game on GitHub, through its public API. That needs no
 * account, and nothing is sent but the request itself.
 */
public final class ReleaseFeed {

    private static final URI GITHUB_API = URI.create("https://api.github.com");
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final Pattern REPOSITORY = Pattern.compile("[A-Za-z0-9-]+/[A-Za-z0-9._-]+");

    private final HttpClient http;
    private final URI api;
    private final String repository;
    private final String userAgent;
    private final JsonMapper json = JsonMapper.builder().build();

    /**
     * @param api        GitHub's API, or a stand-in for tests
     * @param repository the repository the releases are published in, such as {@code owner/name}
     * @param userAgent  the client, which GitHub asks every request to name
     */
    ReleaseFeed(HttpClient http, URI api, String repository, String userAgent) {
        if (!REPOSITORY.matcher(repository).matches()) {
            throw new IllegalArgumentException("Not a GitHub repository: " + repository);
        }
        this.http = Objects.requireNonNull(http);
        this.api = Objects.requireNonNull(api);
        this.repository = repository;
        this.userAgent = Objects.requireNonNull(userAgent);
    }

    /** The releases of a GitHub repository, such as {@code owner/name}, asked for by this version of the game. */
    public static ReleaseFeed github(String repository, Version current) {
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        return new ReleaseFeed(http, GITHUB_API, repository, "Lapidary/" + current);
    }

    /**
     * The newest published release; empty if there is none yet or its tag is not a version.
     *
     * @throws IOException if GitHub cannot be reached or its answer cannot be read
     */
    public Optional<Release> latest() throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(api + "/repos/" + repository + "/releases/latest"))
                .timeout(TIMEOUT)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", userAgent)
                .GET()
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Interrupted while asking GitHub for the latest release");
        }
        if (response.statusCode() == 404) {
            return Optional.empty(); // nothing released yet
        }
        if (response.statusCode() != 200) {
            throw new IOException("GitHub answered with HTTP " + response.statusCode());
        }
        JsonNode release;
        try {
            release = json.readTree(response.body());
        } catch (JacksonException e) {
            throw new IOException("GitHub's answer could not be read", e);
        }
        if (release.path("draft").asBoolean(false) || release.path("prerelease").asBoolean(false)) {
            return Optional.empty();
        }
        String tag = release.path("tag_name").asString("").strip();
        // The page is built from the tag rather than taken from the answer: only a version is trusted.
        return Version.parse(tag).map(version -> new Release(version,
                URI.create("https://github.com/" + repository + "/releases/tag/" + tag)));
    }
}
