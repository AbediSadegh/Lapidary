package dev.lapidary.ui;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.GameState;
import dev.lapidary.session.GameMode;
import dev.lapidary.session.Seat;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;

/** Chooses the seats of an offline game. */
final class LocalSetupView {

    /** What controls a seat in an offline game. */
    enum Controller {
        HUMAN("Human", null),
        EASY("Computer – Easy", Difficulty.EASY),
        NORMAL("Computer – Normal", Difficulty.NORMAL),
        HARD("Computer – Hard", Difficulty.HARD);

        final String label;
        final Difficulty difficulty;

        Controller(String label, Difficulty difficulty) {
            this.label = label;
            this.difficulty = difficulty;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final LapidaryApp app;
    private final List<TextField> names = new ArrayList<>();
    private final List<ComboBox<Controller>> controllers = new ArrayList<>();
    private final GridPane grid = new GridPane();
    private final ModePicker picker;
    private Spinner<Integer> count;

    LocalSetupView(LapidaryApp app) {
        this.app = app;
        this.picker = new ModePicker(app.lastMode());
        for (int i = 0; i < GameState.MAX_PLAYERS; i++) {
            Controller defaultController = i == 0 ? Controller.HUMAN : Controller.NORMAL;
            TextField name = new TextField(i == 0 ? app.playerName() : "");
            ComboBox<Controller> controller = new ComboBox<>();
            controller.getItems().addAll(Controller.values());
            controller.setValue(defaultController);
            int seat = i;
            controller.valueProperty().addListener((obs, old, value) -> {
                if (value != null && value.difficulty != null && (name.getText().isBlank() || isAiName(name.getText()))) {
                    name.setText(LapidaryApp.aiName(seat, value.difficulty));
                } else if (value == Controller.HUMAN && isAiName(name.getText())) {
                    name.setText("Player " + (seat + 1));
                }
            });
            if (i > 0) {
                name.setText(LapidaryApp.aiName(i, Difficulty.NORMAL));
            }
            names.add(name);
            controllers.add(controller);
        }
    }

    private static boolean isAiName(String name) {
        return name.endsWith(" AI)");
    }

    Parent view() {
        Label title = new Label("Play on this computer");
        title.getStyleClass().add("screen-title");
        Label explain = new Label("Choose the game and the players. Several humans take turns at this screen (hot-seat).");
        explain.getStyleClass().add("menu-subtitle");
        explain.setWrapText(true);

        count = new Spinner<>(GameState.MIN_PLAYERS, picker.mode().maxPlayers(), 2);
        count.valueProperty().addListener((obs, old, value) -> layoutSeats(value));
        picker.modeProperty().addListener((obs, old, mode) -> {
            int max = mode.maxPlayers();
            count.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                    mode.minPlayers(), max, Math.min(max, count.getValue())));
            layoutSeats(count.getValue());
        });
        HBox countRow = new HBox(10, new Label("Players"), count);
        countRow.setAlignment(Pos.CENTER_LEFT);

        grid.setHgap(12);
        grid.setVgap(10);
        layoutSeats(2);

        Button back = new Button("Back");
        back.setOnAction(e -> app.showMenu());
        Button start = new Button("Start game");
        start.getStyleClass().add("primary");
        start.setDefaultButton(true);
        start.setOnAction(e -> start(picker.mode(), count.getValue()));
        HBox buttons = new HBox(10, back, start);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        Label game = new Label("Game");
        game.getStyleClass().add("field-label");
        VBox card = new VBox(16, title, explain, game, picker.view(), countRow, grid, buttons);
        card.getStyleClass().add("menu-card");
        card.setPadding(new Insets(30, 40, 30, 40));
        card.setMaxSize(680, Region.USE_PREF_SIZE);
        StackPane root = MenuScreen.wrap(card);
        return root;
    }

    private void layoutSeats(int count) {
        grid.getChildren().clear();
        for (int i = 0; i < count; i++) {
            Label seat = new Label(i == 0 ? "Seat 1 (starts)" : "Seat " + (i + 1));
            seat.getStyleClass().add("field-label");
            grid.addRow(i, seat, names.get(i), controllers.get(i));
        }
    }

    private void start(GameMode mode, int count) {
        List<Seat> seats = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String name = names.get(i).getText().strip();
            if (name.isEmpty()) {
                name = "Player " + (i + 1);
            }
            Controller controller = controllers.get(i).getValue();
            seats.add(controller == Controller.HUMAN ? Seat.human(name) : Seat.ai(name, controller.difficulty));
        }
        if (controllers.getFirst().getValue() == Controller.HUMAN) {
            app.setPlayerName(seats.getFirst().name());
        }
        app.setLastMode(mode);
        app.startLocalGame(mode, seats);
    }
}
