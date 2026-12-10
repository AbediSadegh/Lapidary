package dev.lapidary.profile;

import dev.lapidary.profile.Settings.Animations;
import dev.lapidary.profile.Settings.ComputerPace;
import dev.lapidary.profile.Settings.TableColor;

import java.util.Objects;
import java.util.prefs.Preferences;

/**
 * Keeps the settings in the user's preferences store, which Java places where each platform
 * expects: the registry on Windows, a property list on macOS and a file under the home folder on
 * Linux. Values that are missing or no longer understood fall back to the defaults.
 */
public final class SettingsStore {

    private static final String MASTER = "masterVolume";
    private static final String MUSIC = "musicVolume";
    private static final String EFFECTS = "effectsVolume";
    private static final String MUTED = "muted";
    private static final String FULL_SCREEN = "fullScreen";
    private static final String ANIMATIONS = "animations";
    private static final String TABLE_COLOR = "tableColor";
    private static final String COMPUTER_PACE = "computerPace";
    private static final String HIGHLIGHT = "highlightAffordable";
    private static final String CHECK_FOR_UPDATES = "checkForUpdates";

    private final Preferences node;

    public SettingsStore(Preferences node) {
        this.node = Objects.requireNonNull(node);
    }

    /** The store for this user. */
    public static SettingsStore standard() {
        return new SettingsStore(Preferences.userRoot().node("dev/lapidary/settings"));
    }

    public Settings load() {
        Settings d = Settings.DEFAULTS;
        return new Settings(
                node.getDouble(MASTER, d.masterVolume()),
                node.getDouble(MUSIC, d.musicVolume()),
                node.getDouble(EFFECTS, d.effectsVolume()),
                node.getBoolean(MUTED, d.muted()),
                node.getBoolean(FULL_SCREEN, d.fullScreen()),
                named(Animations.class, node.get(ANIMATIONS, null), d.animations()),
                named(TableColor.class, node.get(TABLE_COLOR, null), d.tableColor()),
                named(ComputerPace.class, node.get(COMPUTER_PACE, null), d.computerPace()),
                node.getBoolean(HIGHLIGHT, d.highlightAffordable()),
                node.getBoolean(CHECK_FOR_UPDATES, d.checkForUpdates()));
    }

    public void save(Settings settings) {
        node.putDouble(MASTER, settings.masterVolume());
        node.putDouble(MUSIC, settings.musicVolume());
        node.putDouble(EFFECTS, settings.effectsVolume());
        node.putBoolean(MUTED, settings.muted());
        node.putBoolean(FULL_SCREEN, settings.fullScreen());
        node.put(ANIMATIONS, settings.animations().name());
        node.put(TABLE_COLOR, settings.tableColor().name());
        node.put(COMPUTER_PACE, settings.computerPace().name());
        node.putBoolean(HIGHLIGHT, settings.highlightAffordable());
        node.putBoolean(CHECK_FOR_UPDATES, settings.checkForUpdates());
    }

    private static <E extends Enum<E>> E named(Class<E> type, String name, E fallback) {
        if (name == null) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
