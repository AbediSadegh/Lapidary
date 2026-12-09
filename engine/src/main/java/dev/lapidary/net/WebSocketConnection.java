package dev.lapidary.net;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * A {@link Connection} to an online server over a WebSocket: each text message is one
 * {@link Protocol} line. Uses the JDK's own WebSocket client, which also answers the server's
 * keep-alive pings.
 */
final class WebSocketConnection extends Connection {

    private final URI uri;
    private final Duration timeout;
    private volatile WebSocket socket;
    /** Set when open() gave up waiting: a handshake that still succeeds is closed at once. */
    private volatile boolean abandoned;
    private volatile WebSocket opened;

    private WebSocketConnection(URI uri, Duration timeout, Handler handler) {
        super(handler);
        this.uri = uri;
        this.timeout = timeout;
    }

    /**
     * Opens the WebSocket; call {@link #start()} to begin exchanging lines.
     *
     * @throws IOException if the server cannot be reached or refuses the connection
     */
    static WebSocketConnection open(HttpClient http, URI uri, Duration timeout, Handler handler) throws IOException {
        WebSocketConnection connection = new WebSocketConnection(uri, timeout, handler);
        CompletableFuture<WebSocket> pending = http.newWebSocketBuilder()
                .connectTimeout(timeout)
                .buildAsync(uri, connection.new Listener());
        try {
            connection.socket = pending.get(timeout.toMillis() * 2, TimeUnit.MILLISECONDS);
            return connection;
        } catch (InterruptedException e) {
            connection.abandon(pending);
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Interrupted while connecting");
        } catch (TimeoutException e) {
            connection.abandon(pending);
            throw new IOException("The server did not answer in time.", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof WebSocketHandshakeException handshake) {
                throw new IOException("The server refused the connection (HTTP "
                        + handshake.getResponse().statusCode() + ").", handshake);
            }
            throw new IOException(cause.getMessage() != null ? cause.getMessage() : cause.toString(), cause);
        }
    }

    /**
     * Gives up on a handshake. Whichever of this and {@link Listener#onOpen} comes second sees
     * the other's write, so a socket that opens anyway is always aborted.
     */
    private void abandon(CompletableFuture<WebSocket> pending) {
        abandoned = true;
        pending.cancel(true);
        pending.thenAccept(WebSocket::abort);
        WebSocket late = opened;
        if (late != null) {
            late.abort();
        }
    }

    @Override
    String remoteAddress() {
        return uri.getHost() + ":" + uri.getPort();
    }

    @Override
    void startReading() {
        socket.request(1);
    }

    @Override
    void write(String line, boolean more) throws IOException {
        await(socket.sendText(line, true));
    }

    @Override
    void finishWriting() throws IOException {
        await(socket.sendClose(WebSocket.NORMAL_CLOSURE, ""));
    }

    @Override
    void closeTransport() {
        WebSocket ws = socket;
        if (ws != null) {
            ws.abort();
        }
    }

    private void await(CompletionStage<?> sending) throws IOException {
        try {
            sending.toCompletableFuture().get(timeout.toMillis() * 2, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Interrupted while sending");
        } catch (TimeoutException e) {
            throw new IOException("Sending timed out", e);
        } catch (ExecutionException e) {
            throw new IOException(e.getCause().getMessage(), e.getCause());
        }
    }

    /** Receives messages one at a time: the next is requested only after this one is handled. */
    private final class Listener implements WebSocket.Listener {
        private final StringBuilder partial = new StringBuilder();

        @Override
        public void onOpen(WebSocket webSocket) {
            // Nothing is requested until start(), so no line reaches the handler early.
            opened = webSocket;
            if (abandoned) {
                webSocket.abort();
            }
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            if (partial.length() + data.length() > Protocol.MAX_LINE) {
                shutdown("The server sent an over-long message.");
                return null;
            }
            partial.append(data);
            if (last) {
                String message = partial.toString();
                partial.setLength(0);
                message.lines().forEach(WebSocketConnection.this::received);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
            shutdown("The server sent binary data.");
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            shutdown(reason == null || reason.isBlank() ? closeReasonOr("The server closed the connection.") : reason);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            shutdown(isClosed() ? closeReason() : "Connection lost: " + error.getMessage());
        }

        private String closeReasonOr(String fallback) {
            String reason = closeReason();
            return reason.equals("Connection closed.") ? fallback : reason;
        }
    }
}
