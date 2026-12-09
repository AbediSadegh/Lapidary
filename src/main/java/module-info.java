/** Lapidary: a gem-trading card game with computer opponents and LAN play. */
module dev.lapidary {
    requires javafx.controls;
    requires java.desktop; // javax.sound for audio and javax.imageio for exporting the icon
    requires java.logging;
    requires java.prefs;

    // The JavaFX launcher instantiates the Application subclass reflectively.
    exports dev.lapidary.ui to javafx.graphics;
}
