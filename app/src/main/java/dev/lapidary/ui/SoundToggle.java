package dev.lapidary.ui;

import dev.lapidary.profile.Settings;
import javafx.beans.value.ChangeListener;
import javafx.scene.Group;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.paint.Color;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.StrokeLineCap;

/** A speaker button that mutes and unmutes all sound, in step with the setting. */
final class SoundToggle {

    private SoundToggle() {
    }

    /**
     * @return the button; it stops following the setting once removed from its scene
     */
    static ToggleButton create(LapidaryApp app) {
        ToggleButton button = new ToggleButton();
        button.getStyleClass().add("sound-toggle");
        button.setFocusTraversable(false);
        button.setTooltip(new Tooltip("Mute or unmute sound (M)"));
        Group on = speaker(false);
        Group off = speaker(true);
        Runnable show = () -> {
            boolean muted = app.settings().muted();
            button.setSelected(muted);
            button.setGraphic(muted ? off : on);
        };
        show.run();
        button.setOnAction(e -> {
            app.updateSettings(s -> s.withMuted(button.isSelected()));
            show.run();
        });
        ChangeListener<Settings> follow = (obs, old, now) -> show.run();
        button.sceneProperty().addListener((obs, old, scene) -> {
            if (scene == null) {
                app.settingsProperty().removeListener(follow);
            } else {
                app.settingsProperty().addListener(follow);
                show.run();
            }
        });
        return button;
    }

    private static Group speaker(boolean muted) {
        Color ink = Color.web("#f1e3c8");
        Polygon body = new Polygon(0, 5, 4, 5, 9, 1, 9, 15, 4, 11, 0, 11);
        body.setFill(ink);
        Group icon = new Group(body);
        if (muted) {
            Line a = new Line(12, 5, 18, 11);
            Line b = new Line(18, 5, 12, 11);
            for (Line l : new Line[] {a, b}) {
                l.setStroke(Color.web("#ff8a80"));
                l.setStrokeWidth(2);
                l.setStrokeLineCap(StrokeLineCap.ROUND);
            }
            icon.getChildren().addAll(a, b);
        } else {
            for (int i = 0; i < 2; i++) {
                double r = 4 + i * 4;
                Arc wave = new Arc(9, 8, r, r, -50, 100);
                wave.setType(ArcType.OPEN);
                wave.setFill(null);
                wave.setStroke(ink);
                wave.setStrokeWidth(1.6);
                wave.setStrokeLineCap(StrokeLineCap.ROUND);
                icon.getChildren().add(wave);
            }
        }
        return icon;
    }
}
