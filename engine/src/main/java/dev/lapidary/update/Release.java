package dev.lapidary.update;

import java.net.URI;
import java.util.Objects;

/**
 * A published release of the game.
 *
 * @param version its version
 * @param page    the web page to download it from
 */
public record Release(Version version, URI page) {

    public Release {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(page, "page");
    }
}
