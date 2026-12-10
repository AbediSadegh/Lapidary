package dev.lapidary.server.web;

import dev.lapidary.net.Protocol;
import dev.lapidary.net.ProtocolException;
import dev.lapidary.server.game.GameRegistry;
import dev.lapidary.server.game.GameRoom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.net.URI;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Connections to games at {@code /play/<code>}: each text message is one {@link Protocol} line,
 * handed to the game, exactly as a LAN host receives them over TCP.
 */
@Component
final class PlayHandler extends TextWebSocketHandler {

    static final String PATH = "/play/";
    private static final Logger LOG = LoggerFactory.getLogger(PlayHandler.class);
    private static final String PEER = "lapidary.peer";
    private static final String ROOM = "lapidary.room";

    private final GameRegistry games;
    private final Set<WebSocketPeer> peers = ConcurrentHashMap.newKeySet();

    PlayHandler(GameRegistry games) {
        this.games = games;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        WebSocketPeer peer = new WebSocketPeer(session);
        peers.add(peer);
        session.getAttributes().put(PEER, peer);
        String code = code(session.getUri());
        Optional<GameRoom> room = games.find(code);
        if (room.isEmpty()) {
            String reason = "There is no game with the code " + code + ".";
            peer.send(Protocol.line(Protocol.REJECT, Protocol.encodeText(reason)));
            peer.close(reason);
            return;
        }
        session.getAttributes().put(ROOM, room.get());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        WebSocketPeer peer = (WebSocketPeer) session.getAttributes().get(PEER);
        GameRoom room = (GameRoom) session.getAttributes().get(ROOM);
        if (peer == null || room == null) {
            return;
        }
        try {
            message.getPayload().lines()
                    .filter(line -> !line.isBlank())
                    .forEach(line -> room.received(peer, line));
        } catch (ProtocolException | IllegalArgumentException e) {
            LOG.debug("Protocol error from {}: {}", session.getId(), e.getMessage());
            peer.close("Protocol error: " + e.getMessage());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        WebSocketPeer peer = (WebSocketPeer) session.getAttributes().get(PEER);
        GameRoom room = (GameRoom) session.getAttributes().get(ROOM);
        if (peer != null) {
            peers.remove(peer);
            peer.stop();
            if (room != null) {
                // Leaving the game closes the connection normally; a dropped one never does. (An idle
                // timeout, which is how a silently dropped connection is noticed, closes it as 1001.)
                room.left(peer, status.getCode() == CloseStatus.NORMAL.getCode());
            }
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        LOG.debug("Connection {} failed", session.getId(), exception);
    }

    /** Keeps connections alive through proxies, and finds the ones that died silently. */
    @Scheduled(fixedRateString = "${lapidary.ping-interval:30s}")
    void ping() {
        peers.forEach(WebSocketPeer::ping);
    }

    private static String code(URI uri) {
        String path = uri == null ? "" : uri.getPath();
        int at = path.lastIndexOf('/');
        return at < 0 ? path : path.substring(at + 1);
    }
}
