package dev.lapidary.profile;

import java.time.Duration;
import java.util.Locale;
import java.util.Objects;

/**
 * The player's preferences. Immutable: change one with its {@code with…} method.
 *
 * @param masterVolume        overall loudness, 0 to 1
 * @param musicVolume         music loudness, 0 to 1
 * @param effectsVolume       sound effect loudness, 0 to 1
 * @param muted               silences everything without losing the volumes
 * @param fullScreen          fills the screen with the game
 * @param animations          how pieces move across the table
 * @param tableColor          the colour of the felt
 * @param computerPace        how long computer players wait before moving
 * @param highlightAffordable outlines the cards the player can buy
 * @param checkForUpdates     asks once a day whether a newer version has been released
 */
public record Settings(double masterVolume, double musicVolume, double effectsVolume, boolean muted,
                       boolean fullScreen, Animations animations, TableColor tableColor,
                       ComputerPace computerPace, boolean highlightAffordable, boolean checkForUpdates) {

    public static final Settings DEFAULTS = new Settings(0.8, 0.55, 0.85, false, false, Animations.FULL,
            TableColor.EMERALD, ComputerPace.NORMAL, true, true);

    public Settings {
        masterVolume = volume(masterVolume);
        musicVolume = volume(musicVolume);
        effectsVolume = volume(effectsVolume);
        Objects.requireNonNull(animations);
        Objects.requireNonNull(tableColor);
        Objects.requireNonNull(computerPace);
    }

    private static double volume(double value) {
        return Double.isNaN(value) ? 0 : Math.clamp(value, 0, 1);
    }

    /** How pieces move across the table. */
    public enum Animations {
        FULL("Full", 1),
        FAST("Fast", 0.5),
        OFF("Off", 0);

        private final String label;
        private final double durationScale;

        Animations(String label, double durationScale) {
            this.label = label;
            this.durationScale = durationScale;
        }

        public String label() {
            return label;
        }

        /** Multiplies animation lengths; 0 means pieces jump straight to their places. */
        public double durationScale() {
            return durationScale;
        }
    }

    /** The colour of the table's felt. */
    public enum TableColor {
        EMERALD("Emerald"),
        SAPPHIRE("Sapphire"),
        RUBY("Ruby"),
        ONYX("Onyx");

        private final String label;

        TableColor(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        /** The style class that paints the felt in this colour. */
        public String styleClass() {
            return "felt-" + name().toLowerCase(Locale.ROOT);
        }
    }

    /** How long computer players pause before moving, so people can follow the game. */
    public enum ComputerPace {
        RELAXED("Relaxed", 1300),
        NORMAL("Normal", 750),
        BRISK("Brisk", 350),
        INSTANT("Instant", 60);

        private final String label;
        private final Duration delay;

        ComputerPace(String label, long millis) {
            this.label = label;
            this.delay = Duration.ofMillis(millis);
        }

        public String label() {
            return label;
        }

        public Duration delay() {
            return delay;
        }
    }

    public Settings withMasterVolume(double value) {
        return new Settings(value, musicVolume, effectsVolume, muted, fullScreen, animations, tableColor,
                computerPace, highlightAffordable, checkForUpdates);
    }

    public Settings withMusicVolume(double value) {
        return new Settings(masterVolume, value, effectsVolume, muted, fullScreen, animations, tableColor,
                computerPace, highlightAffordable, checkForUpdates);
    }

    public Settings withEffectsVolume(double value) {
        return new Settings(masterVolume, musicVolume, value, muted, fullScreen, animations, tableColor,
                computerPace, highlightAffordable, checkForUpdates);
    }

    public Settings withMuted(boolean value) {
        return new Settings(masterVolume, musicVolume, effectsVolume, value, fullScreen, animations, tableColor,
                computerPace, highlightAffordable, checkForUpdates);
    }

    public Settings withFullScreen(boolean value) {
        return new Settings(masterVolume, musicVolume, effectsVolume, muted, value, animations, tableColor,
                computerPace, highlightAffordable, checkForUpdates);
    }

    public Settings withAnimations(Animations value) {
        return new Settings(masterVolume, musicVolume, effectsVolume, muted, fullScreen, value, tableColor,
                computerPace, highlightAffordable, checkForUpdates);
    }

    public Settings withTableColor(TableColor value) {
        return new Settings(masterVolume, musicVolume, effectsVolume, muted, fullScreen, animations, value,
                computerPace, highlightAffordable, checkForUpdates);
    }

    public Settings withComputerPace(ComputerPace value) {
        return new Settings(masterVolume, musicVolume, effectsVolume, muted, fullScreen, animations, tableColor,
                value, highlightAffordable, checkForUpdates);
    }

    public Settings withHighlightAffordable(boolean value) {
        return new Settings(masterVolume, musicVolume, effectsVolume, muted, fullScreen, animations, tableColor,
                computerPace, value, checkForUpdates);
    }

    public Settings withCheckForUpdates(boolean value) {
        return new Settings(masterVolume, musicVolume, effectsVolume, muted, fullScreen, animations, tableColor,
                computerPace, highlightAffordable, value);
    }
}
