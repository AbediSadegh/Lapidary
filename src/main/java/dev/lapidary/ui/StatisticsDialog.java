package dev.lapidary.ui;

import dev.lapidary.profile.Statistics;
import dev.lapidary.profile.Statistics.Tally;
import dev.lapidary.session.GameMode.Family;
import javafx.event.ActionEvent;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.util.function.Function;

/** The player's record in the classic game and the duel. */
final class StatisticsDialog {

    private StatisticsDialog() {
    }

    static void show(LapidaryApp app) {
        Statistics stats = app.statistics();
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(app.stage());
        dialog.setTitle("Statistics");
        dialog.setHeaderText("Your record");
        dialog.getDialogPane().getStyleClass().addAll("lapidary-dialog", "settings-dialog");

        GridPane grid = new GridPane();
        grid.setHgap(28);
        grid.setVgap(8);
        grid.setPadding(new Insets(4, 8, 4, 8));
        ColumnConstraints first = new ColumnConstraints(140);
        ColumnConstraints value = new ColumnConstraints(90);
        value.setHalignment(HPos.RIGHT);
        grid.getColumnConstraints().addAll(first, value, value);
        grid.add(header("Classic"), 1, 0);
        grid.add(header("Duel"), 2, 0);
        int row = 1;
        row = line(grid, row, "Games played", stats, t -> Integer.toString(t.played()));
        row = line(grid, row, "Games won", stats, t -> Integer.toString(t.won()));
        row = line(grid, row, "Win rate", stats, t -> t.played() == 0 ? "–" : t.winPercent() + "%");
        row = line(grid, row, "Best score", stats, t -> t.played() == 0 ? "–" : t.bestScore() + " prestige");
        grid.add(name("Fastest win"), 0, row);
        grid.add(value(stats.classic().fastestWin() == 0 ? "–" : stats.classic().fastestWin() + " rounds"), 1, row);
        grid.add(value(stats.duel().fastestWin() == 0 ? "–" : stats.duel().fastestWin() + " turns"), 2, row++);
        row = line(grid, row, "Winning streak", stats, t -> Integer.toString(t.streak()));
        line(grid, row, "Longest streak", stats, t -> Integer.toString(t.bestStreak()));

        Label note = new Label("Games count when you play alone at this computer, against computer players "
                + "or over the network.");
        note.getStyleClass().add("settings-note");
        note.setWrapText(true);
        note.setMaxWidth(380);
        VBox content = new VBox(14, grid, note);

        ButtonType reset = new ButtonType("Reset", ButtonBar.ButtonData.LEFT);
        dialog.getDialogPane().getButtonTypes().addAll(reset, ButtonType.CLOSE);
        Button resetButton = (Button) dialog.getDialogPane().lookupButton(reset);
        resetButton.setDisable(stats.equals(Statistics.NONE));
        resetButton.addEventFilter(ActionEvent.ACTION, e -> {
            e.consume();
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Forget every game in your record?",
                    ButtonType.YES, ButtonType.NO);
            confirm.initOwner(dialog.getDialogPane().getScene().getWindow());
            confirm.setHeaderText("Reset statistics");
            confirm.showAndWait().filter(b -> b == ButtonType.YES).ifPresent(b -> {
                app.resetStatistics();
                dialog.close();
                show(app);
            });
        });
        dialog.getDialogPane().setContent(content);
        dialog.show();
    }

    private static int line(GridPane grid, int row, String title, Statistics stats, Function<Tally, String> text) {
        grid.add(name(title), 0, row);
        grid.add(value(text.apply(stats.of(Family.CLASSIC))), 1, row);
        grid.add(value(text.apply(stats.of(Family.DUEL))), 2, row);
        return row + 1;
    }

    private static Label header(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("settings-section");
        GridPane.setHalignment(label, HPos.RIGHT);
        return label;
    }

    private static Label name(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("settings-label");
        return label;
    }

    private static Label value(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("settings-value");
        return label;
    }
}
