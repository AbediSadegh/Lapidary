package dev.lapidary.online;

/**
 * What a server says about itself at {@code GET /api/info}.
 *
 * @param protocol the {@link dev.lapidary.net.Protocol#VERSION} its games speak
 * @param games    games on the server, listed or not
 * @param players  people connected to its games
 */
public record ServerInfo(String name, String version, String protocol, int games, int players) {
}
