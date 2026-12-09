package dev.lapidary.net;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A connection that carries {@link Protocol} lines, over TCP on the LAN ({@link SocketConnection})
 * or a WebSocket to an online server ({@link WebSocketConnection}). Writing runs on its own virtual
 * thread, so {@link #send} never blocks the caller; lines arrive one at a time on the handler.
 */
abstract class Connection implements AutoCloseable {

    /** Callbacks run on the connection's reading thread, one at a time. */
    interface Handler {
        void lineReceived(Connection connection, String line);

        void closed(Connection connection, String reason);
    }

    private static final String CLOSE_MARKER = "\u0000close";

    private final Handler handler;
    private final BlockingQueue<String> outbox = new LinkedBlockingQueue<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile String closeReason = "Connection closed.";

    Connection(Handler handler) {
        this.handler = Objects.requireNonNull(handler);
    }

    /** Starts reading and writing. */
    final void start() {
        startReading();
        Thread.ofVirtual().name("lapidary-write-" + remoteAddress()).start(this::writeLoop);
    }

    abstract String remoteAddress();

    /** Begins delivering received lines to {@link #received}. */
    abstract void startReading();

    /**
     * Writes one line.
     *
     * @param more whether further lines are already waiting, so output may be buffered
     */
    abstract void write(String line, boolean more) throws IOException;

    /** Called once everything queued has been written, before {@link #closeTransport}. */
    abstract void finishWriting() throws IOException;

    /** Releases the transport; must not block and may be called more than once. */
    abstract void closeTransport();

    final void send(String line) {
        if (line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Message contains a line break");
        }
        if (!closed.get()) {
            outbox.add(line);
        }
    }

    /** Sends everything already queued, then closes. */
    final void closeAfterSending(String reason) {
        closeReason = reason;
        outbox.add(CLOSE_MARKER);
    }

    @Override
    public final void close() {
        shutdown(closeReason);
    }

    final boolean isClosed() {
        return closed.get();
    }

    /** The reason given to {@link #closeAfterSending}, or the default. */
    final String closeReason() {
        return closeReason;
    }

    /** Hands a received line to the handler; a handler failure drops the connection. */
    final void received(String line) {
        String text = line.strip();
        if (text.isEmpty() || closed.get()) {
            return;
        }
        try {
            handler.lineReceived(this, text);
        } catch (RuntimeException e) {
            // Malformed input from the peer, or a handler failure.
            shutdown("Protocol error: " + e.getMessage());
        }
    }

    /** Closes the connection once and tells the handler why. */
    final void shutdown(String reason) {
        if (closed.compareAndSet(false, true)) {
            closeReason = reason;
            outbox.add(CLOSE_MARKER); // wake the writer
            closeTransport();
            handler.closed(this, reason);
        }
    }

    private void writeLoop() {
        try {
            while (!closed.get()) {
                String line = outbox.take();
                if (line.equals(CLOSE_MARKER)) {
                    if (!closed.get()) {
                        finishWriting();
                    }
                    break;
                }
                write(line, !outbox.isEmpty());
            }
        } catch (IOException e) {
            if (!closed.get()) {
                closeReason = "Connection lost: " + e.getMessage();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            shutdown(closeReason);
        }
    }
}
