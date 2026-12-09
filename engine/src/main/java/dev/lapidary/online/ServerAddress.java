package dev.lapidary.online;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Objects;

/**
 * Where an online server is, from what a person types: {@code games.example.com},
 * {@code 192.168.1.20:8080} or a full {@code https://example.com/lapidary} address.
 *
 * <p>Without a scheme the server is taken to be plain HTTP on {@link #DEFAULT_PORT}, as the server
 * starts by default; a server behind an HTTPS proxy is given with {@code https://}.
 *
 * @param base the server's root, such as {@code http://example.com:8080} (no trailing slash)
 */
public record ServerAddress(URI base) {

    public static final int DEFAULT_PORT = 8080;

    public ServerAddress {
        Objects.requireNonNull(base);
    }

    /**
     * @throws IllegalArgumentException with an explanation a person can act on
     */
    public static ServerAddress parse(String text) {
        String trimmed = text == null ? "" : text.strip();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Enter the server's address.");
        }
        boolean schemeGiven = trimmed.contains("://");
        URI uri;
        try {
            uri = new URI(schemeGiven ? trimmed : "http://" + trimmed);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("That is not a valid address: " + trimmed);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        scheme = switch (scheme) {
            case "http", "ws" -> "http";
            case "https", "wss" -> "https";
            default -> throw new IllegalArgumentException("Use an http:// or https:// address.");
        };
        if (uri.getHost() == null || uri.getHost().isEmpty()) {
            // Java's HTTP client cannot connect to names it does not accept as host names.
            if (uri.getRawAuthority() != null && uri.getRawAuthority().contains("_")) {
                throw new IllegalArgumentException("Server names with an underscore (_) cannot be used. "
                        + "Enter the server's IP address instead, like 192.168.1.20.");
            }
            throw new IllegalArgumentException("That is not a valid address: " + trimmed);
        }
        if (uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("The address should be just the server, like games.example.com:8080.");
        }
        int port = uri.getPort() >= 0 ? uri.getPort() : schemeGiven ? -1 : DEFAULT_PORT;
        String path = uri.getPath() == null ? "" : uri.getPath();
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        try {
            return new ServerAddress(new URI(scheme, null, uri.getHost(), port, path.isEmpty() ? null : path,
                    null, null));
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("That is not a valid address: " + trimmed);
        }
    }

    /** An HTTP API address, such as {@code api/games}. */
    public URI api(String path) {
        return URI.create(base + "/api/" + path);
    }

    /** The WebSocket address of a game. */
    public URI play(String code) {
        String root = base.toString();
        String ws = root.startsWith("https:") ? "wss:" + root.substring("https:".length())
                : "ws:" + root.substring("http:".length());
        return URI.create(ws + "/play/" + code);
    }

    /** The address as a person would type it; {@link #parse} reads it back to the same address. */
    @Override
    public String toString() {
        String text = base.toString();
        // Without a scheme, parse assumes http, and the default port only when none is given.
        if (base.getScheme().equals("http") && base.getPort() >= 0) {
            return text.substring("http://".length());
        }
        return text;
    }
}
