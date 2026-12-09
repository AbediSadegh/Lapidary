package dev.lapidary.online;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerAddressTest {

    @ParameterizedTest
    @CsvSource({
            "games.example.com,             http://games.example.com:8080",
            "  games.example.com:9000  ,    http://games.example.com:9000",
            "192.168.1.20,                  http://192.168.1.20:8080",
            "http://example.com,            http://example.com",
            "https://example.com/lapidary/, https://example.com/lapidary",
            "WSS://Example.com:8443,        https://Example.com:8443",
            "[::1]:8080,                    http://[::1]:8080",
    })
    void whatPeopleTypeBecomesAServerRoot(String typed, String base) {
        assertEquals(URI.create(base), ServerAddress.parse(typed).base());
    }

    @Test
    void apiAndGameAddressesFollowTheScheme() {
        ServerAddress plain = ServerAddress.parse("example.com");
        assertEquals(URI.create("http://example.com:8080/api/games"), plain.api("games"));
        assertEquals(URI.create("ws://example.com:8080/play/ABC234"), plain.play("ABC234"));
        ServerAddress secure = ServerAddress.parse("https://example.com/lapidary");
        assertEquals(URI.create("https://example.com/lapidary/api/info"), secure.api("info"));
        assertEquals(URI.create("wss://example.com/lapidary/play/ABC234"), secure.play("ABC234"));
    }

    @Test
    void theAddressReadsBackTheWayItWasTyped() {
        assertEquals("example.com:8080", ServerAddress.parse("example.com").toString());
        assertEquals("https://example.com", ServerAddress.parse("https://example.com").toString());
        assertEquals("localhost:1", ServerAddress.parse("localhost:1").toString());
        assertEquals("http://example.com", ServerAddress.parse("http://example.com").toString());
        for (String typed : List.of("example.com:9000", "https://example.com/lapidary", "http://example.com",
                "example.com/lapidary")) {
            ServerAddress address = ServerAddress.parse(typed);
            assertEquals(address, ServerAddress.parse(address.toString()));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "ftp://example.com", "http://", "example.com/?q=1", "user@example.com",
            "exa mple.com"})
    void nonsenseIsExplained(String typed) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ServerAddress.parse(typed));
        assertFalse(e.getMessage().isBlank());
    }

    @Test
    void namesJavaCannotConnectToAreExplained() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ServerAddress.parse("my_server.local:8080"));
        assertTrue(e.getMessage().contains("IP address"), e.getMessage());
    }

    @Test
    void codesAreTypedInAnyCase() {
        assertEquals("ABC234", OnlineClient.normalise(" abc234 "));
    }

    @Test
    void gameSummariesCountOpenSeats() {
        GameSummary game = new GameSummary("ABC234", "Ada's game", "CLASSIC", GameSummary.Status.WAITING,
                List.of(new GameSummary.Seat("Ada", GameSummary.SeatKind.PERSON),
                        new GameSummary.Seat("", GameSummary.SeatKind.OPEN)), true);
        assertEquals(1, game.openSeats());
        assertTrue(game.joinable());
        assertTrue(game.gameMode().isPresent());
        assertTrue(new GameSummary("X", "t", "CHESS", GameSummary.Status.PLAYING, List.of(), true).gameMode().isEmpty());
    }
}
