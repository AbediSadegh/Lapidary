/** Lapidary: the desktop game, with computer opponents, LAN play and online play. */
module dev.lapidary {
    requires dev.lapidary.engine;
    requires dev.lapidary.assistant; // Claude as coach and analyst, on the official Anthropic SDK
    requires javafx.controls;
    requires java.desktop; // javax.sound for audio and javax.imageio for exporting the icon
    requires java.logging;
    requires java.prefs;

    // The JavaFX launcher instantiates the Application subclass reflectively.
    exports dev.lapidary.ui to javafx.graphics;
}
