/**
 * The Lapidary game without a user interface: the rules of the classic game and the duel with
 * their modules, computer players, game sessions, the network protocol for LAN games, the client
 * for online servers, and the check for new releases.
 */
module dev.lapidary.engine {
    requires java.logging;
    requires transitive java.net.http; // NetworkClient.connect takes an HttpClient
    requires tools.jackson.databind;

    exports dev.lapidary.ai;
    exports dev.lapidary.core;
    exports dev.lapidary.duel;
    exports dev.lapidary.net;
    exports dev.lapidary.online;
    exports dev.lapidary.session;
    exports dev.lapidary.update;
}
