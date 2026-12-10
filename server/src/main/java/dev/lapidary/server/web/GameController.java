package dev.lapidary.server.web;

import dev.lapidary.net.Protocol;
import dev.lapidary.online.GameSummary;
import dev.lapidary.online.NewGame;
import dev.lapidary.online.ServerInfo;
import dev.lapidary.server.LapidaryProperties;
import dev.lapidary.server.commentary.Commentary;
import dev.lapidary.server.game.GameRegistry;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;

/**
 * The HTTP API the game uses to find and create games. Errors come back as RFC 9457 problem
 * details, whose {@code detail} the game shows to the player.
 */
@RestController
@RequestMapping("/api")
class GameController {

    private final GameRegistry games;
    private final LapidaryProperties properties;
    private final Commentary commentary;
    private final String version;

    GameController(GameRegistry games, LapidaryProperties properties, Commentary commentary,
                   ObjectProvider<BuildProperties> build) {
        this.games = games;
        this.commentary = commentary;
        this.properties = properties;
        BuildProperties info = build.getIfAvailable();
        this.version = info != null && info.getVersion() != null ? info.getVersion() : "development";
    }

    @GetMapping("/info")
    ServerInfo info() {
        return new ServerInfo(properties.name(), version, Protocol.VERSION, games.games(), games.people(),
                commentary.available());
    }

    @GetMapping("/games")
    List<GameSummary> games() {
        return games.listed();
    }

    @GetMapping("/games/{code}")
    GameSummary game(@PathVariable String code) {
        return games.summary(code);
    }

    /**
     * Creates a game. Each client address may hold only a few games at once; behind a proxy, set
     * {@code server.forward-headers-strategy} so the address is the player's, not the proxy's.
     */
    @PostMapping("/games")
    ResponseEntity<GameSummary> create(@RequestBody NewGame request, HttpServletRequest http) {
        GameSummary created = games.create(request, http.getRemoteAddr());
        return ResponseEntity
                .created(ServletUriComponentsBuilder.fromCurrentRequest().path("/{code}")
                        .buildAndExpand(created.code()).toUri())
                .body(created);
    }
}
