package dev.lapidary.ui;

import dev.lapidary.duel.DuelCard;
import dev.lapidary.duel.DuelDescriber;
import dev.lapidary.duel.DuelState;
import dev.lapidary.duel.Token;
import dev.lapidary.duel.Tokens;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The duel's follow-up choices: payment, colours, tokens to return and the Archivist's look. */
final class DuelDialogs {

    /** What to reserve with the Archivist: deck, which card of the top ones, and the order of the rest. */
    record Dig(int level, int keep, boolean swap) {
    }

    private DuelDialogs() {
    }

    /** Asks for a token kind. Empty if cancelled. */
    static Optional<Token> chooseToken(Window owner, String title, String header, List<Token> options) {
        return TurnDialogs.chooseOne(owner, title, header, "Choose", options,
                t -> DuelPieces.token(t, 44), Token::displayName);
    }

    /** Asks how to pay, when there is more than one sensible way. Empty if cancelled. */
    static Optional<Tokens> choosePayment(Window owner, String what, List<Tokens> options) {
        return TurnDialogs.chooseOne(owner, "Payment", "How do you pay for " + what + "?", "Pay", options,
                pay -> pay.isEmpty() ? new Label("free") : DuelPieces.chips(pay, 26), pay -> describe(pay));
    }

    private static String describe(Tokens pay) {
        List<String> parts = new ArrayList<>();
        if (pay.get(Token.GOLD) > 0) {
            parts.add(pay.get(Token.GOLD) + " gold");
        }
        if (pay.get(Token.GLASS) > 0) {
            parts.add(pay.get(Token.GLASS) + " glassware");
        }
        return parts.isEmpty() ? "no gold" : String.join(", ", parts);
    }

    /** Asks which tokens to return to the bag. Empty if cancelled. */
    static Optional<Tokens> chooseDiscard(Window owner, Tokens held, int excess, boolean glassFree) {
        Dialog<Tokens> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Too many tokens");
        dialog.setHeaderText("You may hold 10 tokens. Return " + excess + " to the bag."
                + (glassFree ? "\nYour glassware does not count." : ""));
        ButtonType ok = new ButtonType("Return", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        dialog.getDialogPane().getStyleClass().add("lapidary-dialog");
        Map<Token, Integer> chosen = new EnumMap<>(Token.class);
        Label remaining = new Label();
        remaining.getStyleClass().add("discard-count");
        Runnable refresh = () -> {
            int total = chosen.values().stream().mapToInt(Integer::intValue).sum();
            remaining.setText(total == excess ? "Ready." : "Choose " + (excess - total) + " more.");
            dialog.getDialogPane().lookupButton(ok).setDisable(total != excess);
        };
        HBox row = new HBox(12);
        row.setAlignment(Pos.CENTER);
        for (Token t : Token.values()) {
            if (held.get(t) == 0 || (glassFree && t == Token.GLASS)) {
                continue;
            }
            chosen.put(t, 0);
            Label count = new Label("0 / " + held.get(t));
            count.getStyleClass().add("discard-count");
            Button minus = new Button("−");
            Button plus = new Button("+");
            minus.setOnAction(e -> {
                if (chosen.get(t) > 0) {
                    chosen.merge(t, -1, Integer::sum);
                    count.setText(chosen.get(t) + " / " + held.get(t));
                    refresh.run();
                }
            });
            plus.setOnAction(e -> {
                int total = chosen.values().stream().mapToInt(Integer::intValue).sum();
                if (chosen.get(t) < held.get(t) && total < excess) {
                    chosen.merge(t, 1, Integer::sum);
                    count.setText(chosen.get(t) + " / " + held.get(t));
                    refresh.run();
                }
            });
            VBox column = new VBox(6, DuelPieces.token(t, 40), count, new HBox(4, minus, plus));
            column.setAlignment(Pos.CENTER);
            row.getChildren().add(column);
        }
        VBox content = new VBox(12, row, remaining);
        content.setAlignment(Pos.CENTER);
        content.setPadding(new Insets(10));
        dialog.getDialogPane().setContent(content);
        refresh.run();
        dialog.setResultConverter(button -> {
            if (button != ok) {
                return null;
            }
            Tokens result = Tokens.EMPTY;
            for (Map.Entry<Token, Integer> e : chosen.entrySet()) {
                result = result.plus(e.getKey(), e.getValue());
            }
            return result;
        });
        return dialog.showAndWait();
    }

    /**
     * The Archivist: choose a deck, look at its top cards, keep one; the others go under the
     * deck, in the order chosen. Empty if cancelled.
     */
    static Optional<Dig> dig(Window owner, DuelState state) {
        List<Integer> levels = new ArrayList<>();
        for (int level = 1; level <= 3; level++) {
            if (!state.deck(level).isEmpty()) {
                levels.add(level);
            }
        }
        Optional<Integer> level = levels.size() == 1 ? Optional.of(levels.getFirst())
                : TurnDialogs.chooseOne(owner, "Archivist", "Which deck do you look at?", "Look", levels,
                        l -> DuelCardView.back(l, state.deck(l).size()), l -> "Deck " + DuelDescriber.roman(l));
        if (level.isEmpty()) {
            return Optional.empty();
        }
        int chosenLevel = level.get();
        List<DuelCard> top = state.deck(chosenLevel).subList(0, Math.min(3, state.deck(chosenLevel).size()));

        Dialog<Dig> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Archivist");
        dialog.setHeaderText("Reserve one of the top cards of deck " + DuelDescriber.roman(chosenLevel)
                + ". The others go under the deck.");
        ButtonType ok = new ButtonType("Reserve", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        dialog.getDialogPane().getStyleClass().add("lapidary-dialog");
        ToggleGroup group = new ToggleGroup();
        HBox cards = new HBox(12);
        cards.setAlignment(Pos.CENTER);
        for (int i = 0; i < top.size(); i++) {
            ToggleButton button = new ToggleButton();
            button.setGraphic(DuelCardView.of(top.get(i)));
            button.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            button.setUserData(i);
            button.setToggleGroup(group);
            button.getStyleClass().add("patron-choice");
            cards.getChildren().add(button);
        }
        group.selectToggle(group.getToggles().getFirst());
        CheckBox swap = new CheckBox("Put the other cards back in reverse order");
        swap.setDisable(top.size() < 3);
        Node content = new VBox(12, cards, swap);
        ((VBox) content).setPadding(new Insets(10));
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().lookupButton(ok).disableProperty().bind(group.selectedToggleProperty().isNull());
        dialog.setResultConverter(button -> button == ok
                ? new Dig(chosenLevel, (Integer) group.getSelectedToggle().getUserData(), swap.isSelected())
                : null);
        return dialog.showAndWait();
    }
}
