package dev.lapidary.ui;

import dev.lapidary.audio.SoundEffect;
import dev.lapidary.profile.Settings;
import dev.lapidary.profile.Settings.Animations;
import dev.lapidary.profile.Settings.ComputerPace;
import dev.lapidary.profile.Settings.TableColor;
import javafx.event.ActionEvent;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * The settings window. Every change takes effect at once, so the player hears and sees what they
 * chose, and is remembered for next time.
 */
final class SettingsDialog {

    private final LapidaryApp app;
    private final Dialog<Void> dialog = new Dialog<>();
    private int row;

    private SettingsDialog(LapidaryApp app) {
        this.app = app;
    }

    static void show(LapidaryApp app) {
        new SettingsDialog(app).open();
    }

    private void open() {
        Settings s = app.settings();
        dialog.initOwner(app.stage());
        dialog.setTitle("Settings");
        dialog.setHeaderText("Settings");
        dialog.getDialogPane().getStyleClass().addAll("lapidary-dialog", "settings-dialog");

        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(10);
        grid.setPadding(new Insets(6, 8, 6, 8));
        ColumnConstraints labels = new ColumnConstraints(150);
        labels.setHalignment(HPos.LEFT);
        ColumnConstraints controls = new ColumnConstraints(410);
        controls.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(labels, controls);

        section(grid, "Sound");
        if (!app.audio().isAvailable()) {
            Label none = new Label("No sound output was found on this computer, so the game is silent.");
            none.getStyleClass().add("settings-note");
            none.setWrapText(true);
            grid.add(none, 0, row++, 2, 1);
        }
        volume(grid, "Master volume", s.masterVolume(), Settings::withMasterVolume, null);
        volume(grid, "Music", s.musicVolume(), Settings::withMusicVolume, null);
        volume(grid, "Sound effects", s.effectsVolume(), Settings::withEffectsVolume, SoundEffect.BUY);
        check(grid, "Mute all sound", "Shortcut: M", s.muted(), Settings::withMuted);

        section(grid, "Display");
        check(grid, "Full screen", "Shortcut: " + LapidaryApp.FULL_SCREEN_KEY.getDisplayText(), s.fullScreen(),
                Settings::withFullScreen);
        choices(grid, "Animations", List.of(Animations.values()), s.animations(), Animations::label,
                Settings::withAnimations, null);
        choices(grid, "Table colour", List.of(TableColor.values()), s.tableColor(), TableColor::label,
                Settings::withTableColor, SettingsDialog::swatch);

        section(grid, "Game");
        choices(grid, "Computer players", List.of(ComputerPace.values()), s.computerPace(), ComputerPace::label,
                Settings::withComputerPace, null);
        Label paceNote = new Label("How long computer players pause before each move.");
        paceNote.getStyleClass().add("settings-note");
        grid.add(paceNote, 1, row++);
        check(grid, "Outline cards you can buy", null, s.highlightAffordable(), Settings::withHighlightAffordable);

        section(grid, "Claude assistant");
        Label assistantNote = new Label(app.assistantReady()
                ? "Coaches you against the computer and analyses games among friends. Uses "
                        + app.assistantConfig().model().label() + "."
                : "Coaches you against the computer and analyses games among friends, with your own Claude API key.");
        assistantNote.getStyleClass().add("settings-note");
        assistantNote.setWrapText(true);
        Button assistantSetup = new Button("Set up the assistant…");
        assistantSetup.setOnAction(e -> app.showAssistantSettings());
        grid.add(assistantSetup, 1, row++);
        grid.add(assistantNote, 1, row++);

        section(grid, "Updates");
        check(grid, "Tell me when a new version is out", null, s.checkForUpdates(), Settings::withCheckForUpdates);
        Label updatesNote = new Label("Once a day the game asks GitHub whether a newer release is out. "
                + "Nothing else is sent.");
        updatesNote.getStyleClass().add("settings-note");
        updatesNote.setWrapText(true);
        grid.add(updatesNote, 1, row++);

        ButtonType reset = new ButtonType("Reset to defaults", ButtonBar.ButtonData.LEFT);
        dialog.getDialogPane().getButtonTypes().addAll(reset, ButtonType.CLOSE);
        Button resetButton = (Button) dialog.getDialogPane().lookupButton(reset);
        resetButton.addEventFilter(ActionEvent.ACTION, e -> {
            e.consume();
            app.updateSettings(current -> Settings.DEFAULTS);
            dialog.close();
            show(app);
        });
        dialog.getDialogPane().setContent(grid);
        dialog.show();
    }

    private void section(GridPane grid, String title) {
        Label label = new Label(title);
        label.getStyleClass().add("settings-section");
        GridPane.setMargin(label, new Insets(row == 0 ? 0 : 10, 0, 0, 0));
        grid.add(label, 0, row++, 2, 1);
    }

    private void volume(GridPane grid, String title, double value, BiFunction<Settings, Double, Settings> with,
                        SoundEffect sample) {
        Slider slider = new Slider(0, 100, Math.round(value * 100));
        slider.setBlockIncrement(5);
        slider.setPrefWidth(250);
        Label percent = new Label(Math.round(value * 100) + "%");
        percent.getStyleClass().add("settings-value");
        percent.setMinWidth(44);
        slider.valueProperty().addListener((obs, old, now) -> {
            percent.setText(Math.round(now.doubleValue()) + "%");
            update(current -> with.apply(current, now.doubleValue() / 100));
        });
        if (sample != null) {
            // Let the player hear the new level once they let go.
            slider.setOnMouseReleased(e -> app.sound(sample));
            slider.setOnKeyReleased(e -> app.sound(sample));
        }
        HBox box = new HBox(10, slider, percent);
        box.setAlignment(Pos.CENTER_LEFT);
        grid.add(label(title), 0, row);
        grid.add(box, 1, row++);
    }

    private void check(GridPane grid, String title, String hint, boolean value, BiFunction<Settings, Boolean, Settings> with) {
        CheckBox box = new CheckBox(title);
        box.setSelected(value);
        box.selectedProperty().addListener((obs, old, now) -> update(current -> with.apply(current, now)));
        if (hint == null) {
            grid.add(box, 1, row++);
            return;
        }
        Label shortcut = new Label(hint);
        shortcut.getStyleClass().add("settings-note");
        HBox line = new HBox(14, box, shortcut);
        line.setAlignment(Pos.CENTER_LEFT);
        grid.add(line, 1, row++);
    }

    private <E> void choices(GridPane grid, String title, List<E> options, E value, Function<E, String> name,
                             BiFunction<Settings, E, Settings> with, Function<E, Node> graphic) {
        ToggleGroup group = new ToggleGroup();
        HBox segments = new HBox(0);
        segments.getStyleClass().add("segments");
        for (E option : options) {
            ToggleButton button = new ToggleButton(name.apply(option));
            button.getStyleClass().add("segment");
            button.setMinWidth(Region.USE_PREF_SIZE);
            button.setToggleGroup(group);
            button.setUserData(option);
            button.setSelected(option.equals(value));
            if (graphic != null) {
                button.setGraphic(graphic.apply(option));
            }
            segments.getChildren().add(button);
        }
        group.selectedToggleProperty().addListener((obs, old, now) -> {
            if (now == null) {
                group.selectToggle(old); // one option is always chosen
                return;
            }
            @SuppressWarnings("unchecked")
            E chosen = (E) now.getUserData();
            update(current -> with.apply(current, chosen));
        });
        grid.add(label(title), 0, row);
        grid.add(segments, 1, row++);
    }

    private static Node swatch(TableColor color) {
        Color felt = switch (color) {
            case EMERALD -> Color.web("#2f7357");
            case SAPPHIRE -> Color.web("#2f5a8a");
            case RUBY -> Color.web("#8a2f3c");
            case ONYX -> Color.web("#3d3f46");
        };
        Circle dot = new Circle(6, felt);
        dot.setStroke(Color.web("#c9a25a"));
        StackPane holder = new StackPane(dot);
        Tooltip.install(holder, new Tooltip(color.label() + " felt"));
        return holder;
    }

    private static Label label(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("settings-label");
        return label;
    }

    private void update(UnaryOperator<Settings> change) {
        app.updateSettings(change);
    }
}
