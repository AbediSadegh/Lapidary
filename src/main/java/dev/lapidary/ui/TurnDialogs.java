package dev.lapidary.ui;

import dev.lapidary.core.Card;
import dev.lapidary.core.Gem;
import dev.lapidary.core.Patron;
import dev.lapidary.core.TokenSet;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import javafx.util.Callback;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.control.ListView;
import javafx.scene.control.ListCell;
import javafx.scene.control.ContentDisplay;
import java.util.Optional;

/**
 * The follow-up choices a turn may need: returning tokens, choosing a patron, and the decisions
 * of the expansion modules (colours, cards, trading posts, strongholds).
 */
final class TurnDialogs {

    private TurnDialogs() {
    }

    /** Asks which {@code excess} tokens to return from {@code hand}. Empty if cancelled. */
    static Optional<TokenSet> chooseDiscards(Window owner, TokenSet hand, int excess) {
        Dialog<TokenSet> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Too many tokens");
        dialog.setHeaderText("You may hold at most 10 tokens. Choose " + excess + " to return.");
        ButtonType ok = new ButtonType("Return tokens", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        dialog.getDialogPane().getStyleClass().add("lapidary-dialog");

        int[] returned = new int[Gem.values().length];
        Label status = new Label();
        Node okButton = dialog.getDialogPane().lookupButton(ok);
        List<Runnable> updaters = new ArrayList<>();
        Runnable refresh = () -> {
            updaters.forEach(Runnable::run);
            int remaining = excess - sum(returned);
            status.setText(remaining == 0 ? "Ready." : "Choose " + remaining + " more.");
            okButton.setDisable(remaining != 0);
        };
        HBox row = new HBox(14);
        row.setAlignment(Pos.CENTER);
        for (Gem gem : Gem.values()) {
            int held = hand.get(gem);
            if (held == 0) {
                continue;
            }
            int i = gem.ordinal();
            TokenView token = new TokenView(gem, held, 54);
            Label count = new Label();
            count.getStyleClass().add("discard-count");
            Button minus = new Button("\u2212");
            Button plus = new Button("+");
            minus.setOnAction(e -> {
                if (returned[i] > 0) {
                    returned[i]--;
                    refresh.run();
                }
            });
            plus.setOnAction(e -> {
                if (returned[i] < held && sum(returned) < excess) {
                    returned[i]++;
                    refresh.run();
                }
            });
            token.setOnMouseClicked(e -> plus.fire());
            updaters.add(() -> {
                count.setText("return " + returned[i]);
                token.setCount(held - returned[i]);
                token.setReturned(returned[i]);
                minus.setDisable(returned[i] == 0);
                plus.setDisable(returned[i] == held || sum(returned) == excess);
            });
            row.getChildren().add(column(token, new HBox(4, minus, plus), count));
        }
        refresh.run();

        VBox content = new VBox(16, row, status);
        content.setPadding(new Insets(10));
        content.setAlignment(Pos.CENTER);
        dialog.getDialogPane().setContent(content);
        dialog.setResultConverter(button -> button == ok ? TokenSet.of(returned) : null);
        return dialog.showAndWait();
    }

    /** Asks which of several qualifying patrons visits. Empty if cancelled. */
    static Optional<Patron> choosePatron(Window owner, List<Patron> patrons) {
        Dialog<Patron> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Patron visit");
        dialog.setHeaderText("Several patrons want to visit you. Only one may come this turn.");
        ButtonType ok = new ButtonType("Receive patron", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        dialog.getDialogPane().getStyleClass().add("lapidary-dialog");

        ToggleGroup group = new ToggleGroup();
        HBox row = new HBox(12);
        row.setAlignment(Pos.CENTER);
        for (Patron patron : patrons) {
            ToggleButton button = new ToggleButton();
            button.setGraphic(new PatronView(patron));
            button.setUserData(patron);
            button.setToggleGroup(group);
            button.getStyleClass().add("patron-choice");
            row.getChildren().add(button);
        }
        group.selectToggle(group.getToggles().getFirst());
        row.setPadding(new Insets(10));
        dialog.getDialogPane().setContent(row);
        dialog.setResultConverter(button -> button == ok && group.getSelectedToggle() != null
                ? (Patron) group.getSelectedToggle().getUserData() : null);
        return dialog.showAndWait();
    }

    /** Asks for one of a few options, each shown as a picture with a caption. Empty if cancelled. */
    static <T> Optional<T> chooseOne(Window owner, String title, String header, String okText,
                                     List<T> options, Function<T, Node> picture, Function<T, String> caption) {
        Dialog<T> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(title);
        dialog.setHeaderText(header);
        ButtonType ok = new ButtonType(okText, ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        dialog.getDialogPane().getStyleClass().add("lapidary-dialog");
        ToggleGroup group = new ToggleGroup();
        FlowPane row = new FlowPane(12, 12);
        row.setAlignment(Pos.CENTER);
        row.setPrefWrapLength(720);
        for (T option : options) {
            ToggleButton button = new ToggleButton(caption.apply(option));
            button.setGraphic(picture.apply(option));
            button.setContentDisplay(ContentDisplay.TOP);
            button.setUserData(option);
            button.setToggleGroup(group);
            button.getStyleClass().add("patron-choice");
            button.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2) {
                    ((Button) dialog.getDialogPane().lookupButton(ok)).fire();
                }
            });
            row.getChildren().add(button);
        }
        group.selectToggle(group.getToggles().getFirst());
        dialog.getDialogPane().lookupButton(ok).disableProperty().bind(group.selectedToggleProperty().isNull());
        row.setPadding(new Insets(10));
        dialog.getDialogPane().setContent(row);
        @SuppressWarnings("unchecked")
        Callback<ButtonType, T> result = button -> button == ok && group.getSelectedToggle() != null
                ? (T) group.getSelectedToggle().getUserData() : null;
        dialog.setResultConverter(result);
        return dialog.showAndWait();
    }

    /** Asks for one of many options listed by name. Empty if cancelled. */
    static <T> Optional<T> chooseFromList(Window owner, String title, String header, String okText,
                                          List<T> options, Function<T, String> label) {
        Dialog<T> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(title);
        dialog.setHeaderText(header);
        ButtonType ok = new ButtonType(okText, ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        dialog.getDialogPane().getStyleClass().add("lapidary-dialog");
        ListView<T> list = new ListView<>();
        list.getItems().addAll(options);
        list.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : label.apply(item));
            }
        });
        list.getSelectionModel().selectFirst();
        list.setPrefSize(520, Math.min(420, 32 * options.size() + 12));
        list.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && list.getSelectionModel().getSelectedItem() != null) {
                ((Button) dialog.getDialogPane().lookupButton(ok)).fire();
            }
        });
        dialog.getDialogPane().setContent(list);
        dialog.setResultConverter(button -> button == ok ? list.getSelectionModel().getSelectedItem() : null);
        return dialog.showAndWait();
    }

    /** Asks for a gem colour. Empty if cancelled. */
    static Optional<Gem> chooseGem(Window owner, String title, String header, List<Gem> gems) {
        return chooseOne(owner, title, header, "Choose", gems, gem -> TokenView.chip(gem, 44), Gem::displayName);
    }

    /** Asks for one of several cards. Empty if cancelled. */
    static Optional<Card> chooseCard(Window owner, String title, String header, List<Card> cards) {
        return chooseOne(owner, title, header, "Choose", cards, CardView::faceUp, c -> "");
    }

    /** Asks a yes-or-no question about a card. */
    static boolean confirmCard(Window owner, String title, String header, Card card, String yes, String no) {
        Dialog<Boolean> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(title);
        dialog.setHeaderText(header);
        ButtonType accept = new ButtonType(yes, ButtonBar.ButtonData.YES);
        ButtonType decline = new ButtonType(no, ButtonBar.ButtonData.NO);
        dialog.getDialogPane().getButtonTypes().addAll(accept, decline);
        dialog.getDialogPane().getStyleClass().add("lapidary-dialog");
        StackPane picture = new StackPane(CardView.faceUp(card));
        picture.setPadding(new Insets(10));
        dialog.getDialogPane().setContent(picture);
        dialog.setResultConverter(button -> button == accept);
        return dialog.showAndWait().orElse(false);
    }

    private static VBox column(Node... nodes) {
        VBox box = new VBox(6, nodes);
        box.setAlignment(Pos.CENTER);
        return box;
    }

    private static int sum(int[] values) {
        int total = 0;
        for (int v : values) {
            total += v;
        }
        return total;
    }
}
