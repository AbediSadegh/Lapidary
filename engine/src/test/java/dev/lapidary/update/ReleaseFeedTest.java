package dev.lapidary.update;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Asks a stand-in for GitHub's API, which answers as the test tells it to. */
class ReleaseFeedTest {

    private HttpServer github;
    private volatile int status;
    private volatile String body;
    private final AtomicReference<String> askedFor = new AtomicReference<>();
    private final AtomicReference<String> userAgent = new AtomicReference<>();
    private final AtomicReference<String> accept = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        github = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        github.createContext("/", exchange -> {
            askedFor.set(exchange.getRequestURI().getPath());
            userAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            accept.set(exchange.getRequestHeaders().getFirst("Accept"));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        github.start();
    }

    @AfterEach
    void stop() {
        github.stop(0);
    }

    private ReleaseFeed feed() {
        URI api = URI.create("http://localhost:" + github.getAddress().getPort());
        return new ReleaseFeed(HttpClient.newHttpClient(), api, "AbediSadegh/Lapidary", "Lapidary/1.2.0");
    }

    private void answer(int status, String body) {
        this.status = status;
        this.body = body;
    }

    @Test
    void theLatestReleaseIsReadFromGitHub() throws IOException {
        answer(200, """
                {"tag_name": "v1.3.0", "name": "Lapidary 1.3.0", "draft": false, "prerelease": false,
                 "html_url": "https://example.com/elsewhere", "assets": []}""");
        Release release = feed().latest().orElseThrow();
        assertEquals(Version.parse("1.3.0").orElseThrow(), release.version());
        assertEquals(URI.create("https://github.com/AbediSadegh/Lapidary/releases/tag/v1.3.0"), release.page(),
                "the page is built from the tag, never taken from the answer");
        assertEquals("/repos/AbediSadegh/Lapidary/releases/latest", askedFor.get());
        assertEquals("Lapidary/1.2.0", userAgent.get(), "GitHub asks every client to name itself");
        assertEquals("application/vnd.github+json", accept.get());
    }

    @Test
    void noReleaseYetIsNotAnError() throws IOException {
        answer(404, """
                {"message": "Not Found"}""");
        assertEquals(Optional.empty(), feed().latest());
    }

    @Test
    void preReleasesDraftsAndOddTagsAreNotOffered() throws IOException {
        answer(200, """
                {"tag_name": "v2.0.0", "prerelease": true}""");
        assertEquals(Optional.empty(), feed().latest());
        answer(200, """
                {"tag_name": "v2.0.0", "draft": true}""");
        assertEquals(Optional.empty(), feed().latest());
        answer(200, """
                {"tag_name": "nightly"}""");
        assertEquals(Optional.empty(), feed().latest());
        answer(200, "{}");
        assertEquals(Optional.empty(), feed().latest());
    }

    @Test
    void troubleIsReportedAsAnIoProblem() {
        answer(403, """
                {"message": "API rate limit exceeded"}""");
        IOException limited = assertThrows(IOException.class, () -> feed().latest());
        assertTrue(limited.getMessage().contains("403"), limited.getMessage());

        answer(200, "<html>a captive portal</html>");
        assertThrows(IOException.class, () -> feed().latest());

        github.stop(0);
        assertThrows(IOException.class, () -> feed().latest(), "nobody answers");
    }

    @Test
    void onlyRepositoryNamesAreAccepted() {
        HttpClient http = HttpClient.newHttpClient();
        URI api = URI.create("http://localhost");
        for (String name : new String[] {"", "owner", "owner/", "/name", "owner/name/extra", "own er/name",
                "owner/../name?x"}) {
            assertThrows(IllegalArgumentException.class, () -> new ReleaseFeed(http, api, name, "Lapidary"), name);
        }
        assertEquals(ReleaseFeed.class, ReleaseFeed.github("AbediSadegh/Lapidary", Version.parse("1.2.0").orElseThrow())
                .getClass());
    }
}
