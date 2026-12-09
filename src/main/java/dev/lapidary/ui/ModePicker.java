package dev.lapidary.ui;

import dev.lapidary.core.Expansion;
import dev.lapidary.core.Gem;
import dev.lapidary.session.GameMode;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Chooses the game: the classic game with any of its modules, or the two-player duel with or
 * without the counterfeiters.
 */
final class ModePicker {

    private final ReadOnlyObjectWrapper<GameMode> mode = new ReadOnlyObjectWrapper<>(GameMode.CLASSIC);
    private final ToggleGroup family = new ToggleGroup();
    private final ToggleButton classic = familyButton("Classic", "2 to 4 players", Gem.RED);
    private final ToggleButton duel = familyButton("Duel", "2 players", Gem.BLUE);
    private final Map<Expansion, CheckBox> modules = new EnumMap<>(Expansion.class);
    private final CheckBox counterfeiters = new CheckBox("The Counterfeiters");
    private final VBox classicOptions = new VBox(6);
    private final VBox duelOptions = new VBox(6);
    private final VBox root;

    ModePicker(GameMode initial) {
        classic.setToggleGroup(family);
        duel.setToggleGroup(family);
        HBox families = new HBox(10, classic, duel);
        HBox.setHgrow(classic, Priority.ALWAYS);
        HBox.setHgrow(duel, Priority.ALWAYS);

        for (Expansion.Box box : Expansion.Box.values()) {
            Label boxName = new Label(box.displayName());
            boxName.getStyleClass().add("module-box");
            boxName.setMinWidth(120);
            HBox row = new HBox(14, boxName);
            row.setAlignment(Pos.CENTER_LEFT);
            for (Expansion module : Expansion.values()) {
                if (module.box() == box) {
                    CheckBox check = new CheckBox(module.displayName());
                    check.setTooltip(new Tooltip(describe(module)));
                    check.selectedProperty().addListener((obs, old, on) -> update());
                    modules.put(module, check);
                    row.getChildren().add(check);
                }
            }
            classicOptions.getChildren().add(row);
        }
        counterfeiters.setTooltip(new Tooltip("Counterfeit cards and royals with special powers, plus the "
                + "Counterfeiter tokens that replace pearls."));
        counterfeiters.selectedProperty().addListener((obs, old, on) -> update());
        Label duelNote = new Label("A head-to-head game with its own board, privileges and royal cards.");
        duelNote.getStyleClass().add("menu-subtitle");
        duelNote.setWrapText(true);
        duelOptions.getChildren().addAll(duelNote, counterfeiters);

        root = new VBox(10, families, classicOptions, duelOptions);
        root.getStyleClass().add("mode-picker");

        select(initial);
        family.selectedToggleProperty().addListener((obs, old, now) -> {
            if (now == null) {
                family.selectToggle(old);
            } else {
                update();
            }
        });
    }

    Node view() {
        return root;
    }

    ReadOnlyObjectProperty<GameMode> modeProperty() {
        return mode.getReadOnlyProperty();
    }

    GameMode mode() {
        return mode.get();
    }

    /** Shows a mode without changing the listeners' view of it until the picker is used. */
    void select(GameMode value) {
        family.selectToggle(value.family() == GameMode.Family.DUEL ? duel : classic);
        modules.forEach((module, check) -> check.setSelected(value.expansions().contains(module)));
        counterfeiters.setSelected(value.counterfeiters());
        update();
    }

    private void update() {
        boolean isDuel = family.getSelectedToggle() == duel;
        classicOptions.setVisible(!isDuel);
        classicOptions.setManaged(!isDuel);
        duelOptions.setVisible(isDuel);
        duelOptions.setManaged(isDuel);
        if (isDuel) {
            mode.set(GameMode.duel(counterfeiters.isSelected()));
        } else {
            Set<Expansion> chosen = EnumSet.noneOf(Expansion.class);
            modules.forEach((module, check) -> {
                if (check.isSelected()) {
                    chosen.add(module);
                }
            });
            mode.set(GameMode.classic(chosen));
        }
    }

    static String describe(Expansion module) {
        return switch (module) {
            case CITIES -> "Cities replace the patrons. The first player to claim a city ends the game.";
            case TRADING_POSTS -> "Open trading posts with enough cards of certain colours for lasting powers.";
            case ORIENT -> "A second, smaller row of cards per tier with special effects.";
            case STRONGHOLDS -> "Place strongholds on cards to protect them, and conquer cards with all three.";
        };
    }

    private static ToggleButton familyButton(String title, String detail, Gem gem) {
        Label t = new Label(title);
        t.getStyleClass().add("menu-button-title");
        Label d = new Label(detail);
        d.getStyleClass().add("menu-button-detail");
        HBox content = new HBox(12, Theme.gem(gem, 26), new VBox(1, t, d));
        content.setAlignment(Pos.CENTER_LEFT);
        ToggleButton button = new ToggleButton();
        button.setGraphic(content);
        button.getStyleClass().add("family-button");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setFocusTraversable(false);
        return button;
    }
}
