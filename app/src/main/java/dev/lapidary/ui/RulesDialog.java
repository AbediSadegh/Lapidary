package dev.lapidary.ui;

import dev.lapidary.core.Expansion;
import dev.lapidary.session.GameMode;
import dev.lapidary.session.RuleBook;
import javafx.geometry.Insets;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.stage.Window;

/** Shows the complete rules. */
final class RulesDialog {

    private RulesDialog() {
    }

    /** The rules of every game, starting with the classic game. */
    static void show(Window owner) {
        show(owner, GameMode.CLASSIC);
    }

    /** The rules, opened on the page of the given game. */
    static void show(Window owner, GameMode mode) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("How to play");
        dialog.setHeaderText(mode.describe() + " — rules");
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        Tab classic = tab("Classic", RuleBook.classic());
        tabs.getTabs().add(classic);
        for (Expansion module : Expansion.values()) {
            Tab t = tab(module.displayName(), RuleBook.module(module));
            tabs.getTabs().add(t);
            if (mode.expansions().contains(module) && tabs.getSelectionModel().getSelectedItem() == classic
                    && mode.expansions().size() == 1) {
                tabs.getSelectionModel().select(t);
            }
        }
        Tab duel = tab("Duel", RuleBook.duel());
        Tab counterfeiters = tab("Counterfeiters", RuleBook.counterfeiters());
        tabs.getTabs().addAll(duel, counterfeiters);
        if (mode.family() == GameMode.Family.DUEL) {
            tabs.getSelectionModel().select(duel);
        }
        tabs.setPrefSize(700, 560);
        dialog.getDialogPane().setContent(tabs);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().getStyleClass().add("lapidary-dialog");
        dialog.show();
    }

    private static Tab tab(String title, String rules) {
        Text text = new Text(rules);
        text.getStyleClass().add("rules-text");
        TextFlow flow = new TextFlow(text);
        flow.setPrefWidth(640);
        flow.setPadding(new Insets(8, 12, 8, 4));
        ScrollPane scroll = new ScrollPane(flow);
        scroll.setFitToWidth(true);
        return new Tab(title, scroll);
    }
}
