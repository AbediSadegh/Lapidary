package dev.lapidary.net;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A line-oriented TCP connection. Reading and writing each run on their own virtual thread, so
 * {@link #send} never blocks the caller.
 */
final class Connection implements AutoCloseable {

    /** Callbacks run on the connection's reader thread. */
    interface Handler {
        void lineReceived(Connection connection, String line);

        void closed(Connection connection, String reason);
    }

    private static final String CLOSE_MARKER = "\u0000close";

    private final Socket socket;
    private final Handler handler;
    private final BlockingQueue<String> outbox = new LinkedBlockingQueue<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile String closeReason = "Connection closed.";

    Connection(Socket socket, Handler handler) throws IOException {
        this.socket = Objects.requireNonNull(socket);
        this.handler = Objects.requireNonNull(handler);
        socket.setTcpNoDelay(true);
        socket.setKeepAlive(true);
    }

    void start() {
        Thread.ofVirtual().name("lapidary-read-" + remoteAddress()).start(this::readLoop);
        Thread.ofVirtual().name("lapidary-write-" + remoteAddress()).start(this::writeLoop);
    }

    String remoteAddress() {
        return String.valueOf(socket.getRemoteSocketAddress());
    }

    void send(String line) {
        if (line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Message contains a line break");
        }
        if (!closed.get()) {
            outbox.add(line);
        }
    }

    /** Sends everything already queued, then closes. */
    void closeAfterSending(String reason) {
        closeReason = reason;
        outbox.add(CLOSE_MARKER);
    }

    @Override
    public void close() {
        shutdown(closeReason);
    }

    private void readLoop() {
        try (Reader reader = new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)) {
            StringBuilder line = new StringBuilder();
            int c;
            while ((c = reader.read()) != -1) {
                if (c == '\n') {
                    String text = line.toString().strip();
                    line.setLength(0);
                    if (!text.isEmpty()) {
                        handler.lineReceived(this, text);
                    }
                } else if (line.length() >= Protocol.MAX_LINE) {
                    shutdown("The other side sent an over-long message.");
                    return;
                } else {
                    line.append((char) c);
                }
            }
            shutdown(closeReason);
        } catch (IOException e) {
            shutdown(closed.get() ? closeReason : "Connection lost: " + e.getMessage());
        } catch (RuntimeException e) {
            // Malformed input from the peer, or a handler failure: drop the connection.
            shutdown("Protocol error: " + e.getMessage());
        }
    }

    private void writeLoop() {
        try (Writer writer = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)) {
            while (!closed.get()) {
                String line = outbox.take();
                if (line.equals(CLOSE_MARKER)) {
                    writer.flush();
                    break;
                }
                writer.write(line);
                writer.write('\n');
                if (outbox.isEmpty()) {
                    writer.flush();
                }
            }
        } catch (IOException e) {
            closeReason = "Connection lost: " + e.getMessage();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            shutdown(closeReason);
        }
    }

    private void shutdown(String reason) {
        if (closed.compareAndSet(false, true)) {
            closeReason = reason;
            outbox.add(CLOSE_MARKER); // wake the writer
            try {
                socket.close();
            } catch (IOException ignored) {
                // closing anyway
            }
            handler.closed(this, reason);
        }
    }
}
