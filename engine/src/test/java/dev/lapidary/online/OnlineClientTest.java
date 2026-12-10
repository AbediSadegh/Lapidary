package dev.lapidary.online;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The client against a stand-in server, for what the end-to-end tests cannot vary. */
class OnlineClientTest {

    private HttpServer server;
    private volatile String body;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private OnlineClient client() {
        return new OnlineClient(ServerAddress.parse("localhost:" + server.getAddress().getPort()));
    }

    @Test
    void serversThatPredateCommentaryStillReadFine() throws IOException {
        body = """
                {"name": "Old server", "version": "1.2.0", "protocol": "LAPIDARY-3", "games": 1, "players": 2}""";
        ServerInfo old = client().info();
        assertEquals("Old server", old.name());
        assertFalse(old.commentary());

        body = """
                [{"code": "ABC234", "title": "Ada's game", "mode": "CLASSIC", "status": "WAITING",
                  "seats": [{"name": "", "kind": "OPEN"}], "listed": true}]""";
        assertFalse(client().games().getFirst().commentary());
    }

    @Test
    void commentaryIsReadWhenOffered() throws IOException {
        body = """
                {"name": "New server", "version": "1.3.0", "protocol": "LAPIDARY-4", "games": 0, "players": 0,
                 "commentary": true}""";
        assertTrue(client().info().commentary());
        body = """
                [{"code": "ABC234", "title": "Ada's game", "mode": "CLASSIC", "status": "WAITING",
                  "seats": [{"name": "", "kind": "OPEN"}], "listed": true, "commentary": true}]""";
        assertTrue(client().games().getFirst().commentary());
    }
}
