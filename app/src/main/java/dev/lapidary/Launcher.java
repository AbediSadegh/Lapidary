package dev.lapidary;

import dev.lapidary.ui.LapidaryApp;
import javafx.application.Application;

/** Entry point. A separate class from the {@link Application} keeps classpath launches working. */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        Application.launch(LapidaryApp.class, args);
    }
}
