package dev.lapidary.server.web;

import dev.lapidary.server.game.Peer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * A player's WebSocket. Lines are queued and written by the connection's own virtual thread, the
 * only thread that touches the socket, so a slow player never holds up a game.
 */
final class WebSocketPeer implements Peer {

    private static final Logger LOG = LoggerFactory.getLogger(WebSocketPeer.class);
    /** A player this far behind is not keeping up, and is disconnected. */
    private static final int MAX_QUEUED = 1_000;
    /** WebSocket close reasons are limited to 123 bytes. */
    private static final int MAX_CLOSE_REASON = 120;

    private sealed interface Outgoing permits Text, Ping, Close, Stop {
    }

    private record Text(String line) implements Outgoing {
    }

    private record Ping() implements Outgoing {
    }

    private record Close(CloseStatus status) implements Outgoing {
    }

    private record Stop() implements Outgoing {
    }

    private final WebSocketSession session;
    private final BlockingQueue<Outgoing> outbox = new LinkedBlockingQueue<>(MAX_QUEUED);

    WebSocketPeer(WebSocketSession session) {
        this.session = session;
        Thread.ofVirtual().name("lapidary-ws-" + session.getId()).start(this::writeLoop);
    }

    @Override
    public void send(String line) {
        enqueue(new Text(line));
    }

    @Override
    public void close(String reason) {
        enqueue(new Close(CloseStatus.NORMAL.withReason(shorten(reason))));
    }

    /** Checks the connection is alive; the player's client answers on its own. */
    void ping() {
        enqueue(new Ping());
    }

    /** The connection has closed: lets the writer finish. */
    void stop() {
        outbox.clear();
        outbox.offer(new Stop());
    }

    private void enqueue(Outgoing message) {
        if (!outbox.offer(message)) {
            LOG.info("Disconnecting {}: too far behind", session.getId());
            outbox.clear();
            outbox.offer(new Close(CloseStatus.POLICY_VIOLATION.withReason("Your connection is too slow.")));
        }
    }

    private void writeLoop() {
        try {
            while (true) {
                switch (outbox.take()) {
                    case Text text -> session.sendMessage(new TextMessage(text.line()));
                    case Ping ignored -> session.sendMessage(new PingMessage());
                    case Close close -> {
                        session.close(close.status());
                        return;
                    }
                    case Stop ignored -> {
                        return;
                    }
                }
            }
        } catch (IOException | IllegalStateException e) {
            // The player's connection broke; closing it tells the game they left.
            LOG.debug("Writing to {} failed", session.getId(), e);
            try {
                session.close(CloseStatus.SERVER_ERROR);
            } catch (IOException ignored) {
                // already gone
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String shorten(String reason) {
        String text = reason == null ? "" : reason;
        while (text.getBytes(StandardCharsets.UTF_8).length > MAX_CLOSE_REASON) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }
}
