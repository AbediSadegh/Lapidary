package dev.lapidary.server.commentary;

import dev.lapidary.assistant.LanguageModel;
import dev.lapidary.net.ClientSession;
import dev.lapidary.net.NetworkClient;
import dev.lapidary.online.GameSummary;
import dev.lapidary.online.NewGame;
import dev.lapidary.online.OnlineClient;
import dev.lapidary.online.ServerAddress;
import dev.lapidary.session.GameMode;
import dev.lapidary.session.SessionListener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Live commentary from a running server, with a stand-in for Claude. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"lapidary.computer-delay=0ms", "lapidary.commentary.enabled=false"})
@Timeout(60)
class CommentaryServerTest {

    /** Commentary written by a stand-in for Claude, with no pause between lines. */
    @TestConfiguration
    static class StandIn {
        @Bean
        @Primary
        Commentary standInCommentary(Clock clock) {
            LanguageModel writer = (prompt, onText) -> prompt.request().contains("just begun")
                    ? "Welcome, Ada and Bo!" : "What a turn!";
            return new Commentary(writer, new CommentaryProperties(true, "", "claude-opus-5-5", 40, Duration.ZERO),
                    clock, Executors.newVirtualThreadPerTaskExecutor());
        }
    }

    @Value("${local.server.port}")
    private int port;

    private final List<NetworkClient> clients = new ArrayList<>();

    @AfterEach
    void leave() {
        clients.forEach(NetworkClient::close);
    }

    /** Records the commentary a player hears. */
    private static final class Listener implements NetworkClient.Listener {
        final CompletableFuture<ClientSession<?, ?>> started = new CompletableFuture<>();
        final BlockingQueue<String> heard = new LinkedBlockingQueue<>();

        @Override
        public void welcomed(int seat) {
        }

        @Override
        public void lobbyChanged(GameMode mode, List<NetworkClient.LobbyEntry> entries) {
        }

        @Override
        public void rejected(String reason) {
        }

        @Override
        public void started(ClientSession<?, ?> session) {
            listen(session);
            started.complete(session);
        }

        private <S, M> void listen(ClientSession<S, M> session) {
            session.addListener(new SessionListener<S, M>() {
                @Override
                public void commented(String text) {
                    heard.add(text);
                }
            });
        }

        @Override
        public void chat(String from, String text) {
        }

        @Override
        public void disconnected(String reason) {
        }
    }

    @Test
    void playersHearTheCommentaryOfAGameThatAskedForIt() throws Exception {
        OnlineClient online = new OnlineClient(ServerAddress.parse("localhost:" + port));
        assertTrue(online.info().commentary(), "the server offers commentary");

        GameSummary plain = online.create(new NewGame("Ada", GameMode.CLASSIC.encode(),
                List.of(NewGame.Seat.person(), NewGame.Seat.person()), false));
        assertFalse(plain.commentary(), "only for games that ask for it");

        GameSummary game = online.create(new NewGame("Ada", GameMode.CLASSIC.encode(),
                List.of(NewGame.Seat.person(), NewGame.Seat.person()), true, true));
        assertTrue(game.commentary());
        assertTrue(online.games().stream().filter(g -> g.code().equals(game.code())).findFirst().orElseThrow()
                .commentary(), "the list says so");

        Listener ada = new Listener();
        Listener bo = new Listener();
        clients.add(online.join(game.code(), "Ada", ada));
        Thread.sleep(200);
        clients.add(online.join(game.code(), "Bo", bo));
        assertNotNull(ada.started.get(10, TimeUnit.SECONDS));
        assertEquals("Welcome, Ada and Bo!", ada.heard.poll(10, TimeUnit.SECONDS));
        assertEquals("Welcome, Ada and Bo!", bo.heard.poll(10, TimeUnit.SECONDS));
    }
}
