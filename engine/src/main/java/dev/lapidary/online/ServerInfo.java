package dev.lapidary.online;

/**
 * What a server says about itself at {@code GET /api/info}.
 *
 * @param protocol the {@link dev.lapidary.net.Protocol#VERSION} its games speak
 * @param games    games on the server, listed or not
 * @param players    people connected to its games
 * @param commentary whether its games may have live commentary; false from servers that predate it
 */
public record ServerInfo(String name, String version, String protocol, int games, int players, Boolean commentary) {

    public ServerInfo {
        commentary = Boolean.TRUE.equals(commentary);
    }

    /** A server without live commentary. */
    public ServerInfo(String name, String version, String protocol, int games, int players) {
        this(name, version, protocol, games, players, false);
    }
}
