package dev.lapidary.profile;

import java.nio.file.Path;
import java.util.Locale;
import java.util.function.UnaryOperator;

/** Where the game keeps its files, following each platform's convention. */
public final class AppDirs {

    /** Overrides the folder, for example to keep a portable copy on a USB stick. */
    public static final String HOME_PROPERTY = "lapidary.home";

    private AppDirs() {
    }

    /**
     * The folder for saved games: {@code %APPDATA%\Lapidary} on Windows,
     * {@code ~/Library/Application Support/Lapidary} on macOS and
     * {@code $XDG_DATA_HOME/lapidary} (normally {@code ~/.local/share/lapidary}) elsewhere.
     */
    public static Path dataDirectory() {
        String override = System.getProperty(HOME_PROPERTY);
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        return dataDirectory(System.getProperty("os.name", ""), Path.of(System.getProperty("user.home", ".")),
                System::getenv);
    }

    /** The folder for an operating system, home folder and environment; for tests. */
    static Path dataDirectory(String osName, Path home, UnaryOperator<String> environment) {
        String os = osName.toLowerCase(Locale.ROOT);
        if (os.startsWith("windows")) {
            String appData = environment.apply("APPDATA");
            Path base = present(appData) ? Path.of(appData) : home.resolve("AppData").resolve("Roaming");
            return base.resolve("Lapidary");
        }
        if (os.startsWith("mac")) {
            return home.resolve("Library").resolve("Application Support").resolve("Lapidary");
        }
        String xdg = environment.apply("XDG_DATA_HOME");
        Path base = present(xdg) && Path.of(xdg).isAbsolute() ? Path.of(xdg) : home.resolve(".local").resolve("share");
        return base.resolve("lapidary");
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
