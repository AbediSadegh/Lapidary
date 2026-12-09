package dev.lapidary.net;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** A {@link Connection} over TCP, one line per message, for LAN games. */
final class SocketConnection extends Connection {

    private final Socket socket;
    private final Writer writer;

    SocketConnection(Socket socket, Handler handler) throws IOException {
        super(handler);
        this.socket = Objects.requireNonNull(socket);
        socket.setTcpNoDelay(true);
        socket.setKeepAlive(true);
        this.writer = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
    }

    @Override
    String remoteAddress() {
        return String.valueOf(socket.getRemoteSocketAddress());
    }

    @Override
    void startReading() {
        Thread.ofVirtual().name("lapidary-read-" + remoteAddress()).start(this::readLoop);
    }

    @Override
    void write(String line, boolean more) throws IOException {
        writer.write(line);
        writer.write('\n');
        if (!more) {
            writer.flush();
        }
    }

    @Override
    void finishWriting() throws IOException {
        writer.flush();
    }

    @Override
    void closeTransport() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // closing anyway
        }
    }

    private void readLoop() {
        try (Reader reader = new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)) {
            StringBuilder line = new StringBuilder();
            int c;
            while ((c = reader.read()) != -1) {
                if (c == '\n') {
                    received(line.toString());
                    line.setLength(0);
                } else if (line.length() >= Protocol.MAX_LINE) {
                    shutdown("The other side sent an over-long message.");
                    return;
                } else {
                    line.append((char) c);
                }
            }
            shutdown(closeReason());
        } catch (IOException e) {
            shutdown(isClosed() ? closeReason() : "Connection lost: " + e.getMessage());
        }
    }
}
