package dev.lapidary.ui;

import dev.lapidary.assistant.AssistantException;
import dev.lapidary.assistant.Claude;
import dev.lapidary.assistant.ClaudeModel;
import dev.lapidary.profile.AssistantConfig;
import javafx.application.Platform;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * Sets up the Claude assistant: the API key, the model, and the coach's tips. Changes take effect
 * at once and are remembered; the key can be checked without asking Claude anything.
 */
final class AssistantSettingsDialog {

    private final LapidaryApp app;

    private AssistantSettingsDialog(LapidaryApp app) {
        this.app = app;
    }

    static void show(LapidaryApp app) {
        new AssistantSettingsDialog(app).open();
    }

    private void open() {
        AssistantConfig config = app.assistantConfig();
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(app.stage());
        dialog.setTitle("Claude assistant");
        dialog.setHeaderText("Claude: your coach and analyst");
        dialog.getDialogPane().getStyleClass().addAll("lapidary-dialog", "settings-dialog");

        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(10);
        grid.setPadding(new Insets(6, 8, 6, 8));
        ColumnConstraints labels = new ColumnConstraints(130);
        labels.setHalignment(HPos.LEFT);
        ColumnConstraints controls = new ColumnConstraints(430);
        controls.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(labels, controls);
        int row = 0;

        Label intro = note("Playing the computer alone, Claude coaches you: it suggests moves and explains them, "
                + "and teaches the rules and strategy. With friends at this computer, it analyses the game for "
                + "everyone. Online games may have live commentary from the server.");
        grid.add(intro, 0, row++, 2, 1);

        PasswordField key = new PasswordField();
        key.setPromptText("sk-ant-…");
        key.setText(config.apiKey());
        key.textProperty().addListener((obs, old, now) -> app.updateAssistant(c -> c.withApiKey(now)));
        Button check = new Button("Check");
        Label checked = new Label();
        checked.setWrapText(true);
        checked.getStyleClass().add("settings-note");
        check.setOnAction(e -> check(check, checked));
        HBox keyRow = new HBox(10, key, check);
        HBox.setHgrow(key, Priority.ALWAYS);
        keyRow.setAlignment(Pos.CENTER_LEFT);
        grid.add(new Label("API key"), 0, row);
        grid.add(keyRow, 1, row++);
        grid.add(checked, 1, row++);
        grid.add(note("Leave it empty to use the ANTHROPIC_API_KEY environment variable or a sign-in made with "
                + "`ant auth login`. Get a key at console.anthropic.com. It is kept in your user settings on "
                + "this computer."), 1, row++);

        ToggleGroup models = new ToggleGroup();
        VBox choices = new VBox(6);
        for (ClaudeModel model : ClaudeModel.values()) {
            RadioButton choice = new RadioButton(model.label() + " — " + model.note());
            choice.setToggleGroup(models);
            choice.setSelected(model == config.model());
            choice.setOnAction(e -> app.updateAssistant(c -> c.withModel(model)));
            choices.getChildren().add(choice);
        }
        grid.add(new Label("Model"), 0, row);
        grid.add(choices, 1, row++);

        CheckBox tips = new CheckBox("The coach comments on each of my turns");
        tips.setSelected(config.tips());
        tips.selectedProperty().addListener((obs, old, now) -> app.updateAssistant(c -> c.withTips(now)));
        grid.add(tips, 1, row++);
        grid.add(note("When you ask, the game sends the position and your question to Anthropic, which bills your "
                + "API account; tips send one short request after each of your turns. Nothing is sent "
                + "otherwise."), 1, row++);

        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.show();
    }

    /** Asks the API whether the key may use the chosen model; costs nothing. */
    private void check(Button check, Label result) {
        AssistantConfig config = app.assistantConfig();
        check.setDisable(true);
        result.setText("Checking…");
        Thread.ofVirtual().start(() -> {
            String outcome;
            try (Claude claude = Claude.connect(config.key(), config.model())) {
                claude.check();
                outcome = config.model().label() + " is ready.";
            } catch (AssistantException e) {
                outcome = e.getMessage();
            } catch (RuntimeException e) {
                outcome = "No Claude API key: add one above.";
            }
            String text = outcome;
            Platform.runLater(() -> {
                check.setDisable(false);
                result.setText(text);
            });
        });
    }

    private static Label note(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("settings-note");
        label.setWrapText(true);
        return label;
    }
}
