/**
 * Playing on an online Lapidary server: the server's HTTP API ({@link dev.lapidary.online.ServerInfo},
 * {@link dev.lapidary.online.GameSummary}, {@link dev.lapidary.online.NewGame}), the address rules
 * ({@link dev.lapidary.online.ServerAddress}) and the client ({@link dev.lapidary.online.OnlineClient}).
 *
 * <p>Games themselves run over a WebSocket at {@code /play/<code>}, one {@link dev.lapidary.net.Protocol}
 * line per text message, exactly like a LAN game.
 */
package dev.lapidary.online;
