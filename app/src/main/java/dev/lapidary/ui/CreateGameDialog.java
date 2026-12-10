package dev.lapidary.ui;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.online.NewGame;
import dev.lapidary.session.GameMode;
import javafx.geometry.Pos;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Chooses a game to create on a server: the game and its modules, who sits in each seat, and
 * whether it appears in the public list. The creator always takes the first seat for a person.
 */
final class CreateGameDialog {

    /** Who fills a seat other than the creator's. */
    private enum Choice {
        PERSON("A person online", null),
        EASY("Computer – Easy", Difficulty.EASY),
        NORMAL("Computer – Normal", Difficulty.NORMAL),
        HARD("Computer – Hard", Difficulty.HARD);

        final String label;
        final Difficulty difficulty;

        Choice(String label, Difficulty difficulty) {
            this.label = label;
            this.difficulty = difficulty;
        }

        NewGame.Seat seat() {
            return difficulty == null ? NewGame.Seat.person() : NewGame.Seat.computerPlayer(difficulty);
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final LapidaryApp app;
    private final ModePicker picker;
    private final Spinner<Integer> count;
    private final GridPane seatsGrid = new GridPane();
    private final List<ComboBox<Choice>> choices = new ArrayList<>();
    private final CheckBox listed = new CheckBox("Show it in the server's list, so anyone can join");
    private final CheckBox commentary = new CheckBox("Live commentary, written by Claude on the server");
    private final boolean commentaryOffered;

    private CreateGameDialog(LapidaryApp app, boolean commentaryOffered) {
        this.app = app;
        this.commentaryOffered = commentaryOffered;
        this.picker = new ModePicker(app.lastMode());
        GameMode mode = picker.mode();
        this.count = new Spinner<>(mode.minPlayers(), mode.maxPlayers(), mode.minPlayers());
    }

    /**
     * Asks, and returns the request to send, or empty if the player cancelled.
     *
     * @param commentaryOffered whether the server can give games live commentary
     */
    static Optional<NewGame> show(LapidaryApp app, boolean commentaryOffered) {
        return new CreateGameDialog(app, commentaryOffered).ask();
    }

    private Optional<NewGame> ask() {
        Dialog<NewGame> dialog = new Dialog<>();
        dialog.initOwner(app.stage());
        dialog.setTitle("Create a game");
        dialog.setHeaderText("Create an online game");
        dialog.getDialogPane().getStyleClass().addAll("lapidary-dialog", "settings-dialog");

        picker.modeProperty().addListener((obs, old, mode) -> {
            app.setLastMode(mode);
            count.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                    mode.minPlayers(), mode.maxPlayers(), Math.min(mode.maxPlayers(), count.getValue())));
            showSeats();
        });
        count.valueProperty().addListener((obs, old, value) -> showSeats());
        count.setPrefWidth(80);
        seatsGrid.setHgap(14);
        seatsGrid.setVgap(8);
        showSeats();
        listed.setSelected(true);
        commentary.setSelected(commentaryOffered);
        commentary.setVisible(commentaryOffered);
        commentary.setManaged(commentaryOffered);

        Label game = new Label("Game");
        game.getStyleClass().add("settings-section");
        Label players = new Label("Players");
        players.getStyleClass().add("settings-section");
        HBox countRow = new HBox(10, new Label("Seats"), count);
        countRow.setAlignment(Pos.CENTER_LEFT);
        Label note = new Label("The game starts as soon as every seat for a person is taken.");
        note.getStyleClass().add("settings-note");
        VBox content = new VBox(12, game, picker.view(), players, countRow, seatsGrid, note, listed, commentary);
        content.setPrefWidth(560);
        dialog.getDialogPane().setContent(content);

        ButtonType create = new ButtonType("Create game", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, create);
        dialog.setResultConverter(button -> button == create ? request() : null);
        return dialog.showAndWait();
    }

    private NewGame request() {
        List<NewGame.Seat> seats = new ArrayList<>();
        seats.add(NewGame.Seat.person());
        choices.forEach(choice -> seats.add(choice.getValue().seat()));
        return new NewGame(app.playerName(), picker.mode().encode(), seats, listed.isSelected(),
                commentaryOffered && commentary.isSelected());
    }

    /** One row per seat, keeping the choices already made. */
    private void showSeats() {
        int seats = count.getValue();
        while (choices.size() < seats - 1) {
            ComboBox<Choice> choice = new ComboBox<>();
            choice.getItems().addAll(Choice.values());
            choice.setValue(choices.isEmpty() ? Choice.PERSON : Choice.NORMAL);
            choices.add(choice);
        }
        while (choices.size() > seats - 1) {
            choices.removeLast();
        }
        seatsGrid.getChildren().clear();
        Label you = new Label(app.playerName() + " (you)");
        you.getStyleClass().add("settings-value");
        seatsGrid.addRow(0, new Label("Seat 1"), you);
        for (int i = 0; i < choices.size(); i++) {
            seatsGrid.addRow(i + 1, new Label("Seat " + (i + 2)), choices.get(i));
        }
    }
}
