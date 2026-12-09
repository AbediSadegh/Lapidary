package dev.lapidary.ui;

import dev.lapidary.core.Gem;
import javafx.css.PseudoClass;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

/**
 * A poker-chip style token with a count badge. A stacked token shows a pile whose height follows
 * the count; its overall size is fixed, so changing the count never moves anything around it.
 */
final class TokenView extends Pane {

    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");
    private static final int MAX_LAYERS = 7;
    private static final double LAYER_STEP = 3.5;

    private final Gem gem;
    private final double diameter;
    private final boolean stacked;
    private final Pane layers = new Pane();
    private final Node chip;
    private final Label badge = new Label();
    private final Label mark = new Label();

    TokenView(Gem gem, int count, double diameter) {
        this(gem, count, diameter, false);
    }

    TokenView(Gem gem, int count, double diameter, boolean stacked) {
        this.gem = gem;
        this.diameter = diameter;
        this.stacked = stacked;
        getStyleClass().add("token");
        double height = diameter + (stacked ? (MAX_LAYERS - 1) * LAYER_STEP : 0);
        setMinSize(diameter, height);
        setPrefSize(diameter, height);
        setMaxSize(diameter, height);

        chip = chip(gem, diameter);
        badge.getStyleClass().add("token-count");
        mark.getStyleClass().add("token-selected");
        mark.setVisible(false);
        getChildren().addAll(layers, chip, badge, mark);
        setCount(count);
    }

    Gem gem() {
        return gem;
    }

    /** The top chip: where tokens fly from and to. */
    Node chipNode() {
        return chip;
    }

    /** A single chip, used for flying tokens and small previews. */
    static Pane chip(Gem gem, double diameter) {
        double r = diameter / 2;
        Circle rim = new Circle(r, r, r, Theme.color(gem).darker());
        Circle face = new Circle(r, r, r * 0.84, Theme.color(gem));
        face.setStroke(Color.color(1, 1, 1, gem == Gem.WHITE ? 0.95 : 0.6));
        face.getStrokeDashArray().addAll(r * 0.34, r * 0.26);
        face.setStrokeWidth(r * 0.13);
        rim.setEffect(new DropShadow(r * 0.3, Color.color(0, 0, 0, 0.45)));
        Node gemShape = Theme.gem(gem, diameter * 0.52);
        StackPane centred = new StackPane(gemShape);
        centred.setMinSize(diameter, diameter);
        centred.setMaxSize(diameter, diameter);
        Pane chip = new Pane(rim, face, centred);
        chip.setMinSize(diameter, diameter);
        chip.setPrefSize(diameter, diameter);
        chip.setMaxSize(diameter, diameter);
        return chip;
    }

    void setCount(int count) {
        badge.setText(Integer.toString(count));
        chip.setOpacity(count == 0 ? 0.3 : 1.0);
        if (stacked) {
            layers.getChildren().clear();
            int shown = Math.min(MAX_LAYERS, count) - 1;
            double top = (MAX_LAYERS - 1 - Math.max(0, shown)) * LAYER_STEP;
            for (int i = shown; i >= 1; i--) {
                Circle layer = new Circle(diameter / 2, top + diameter / 2 + i * LAYER_STEP, diameter / 2,
                        Theme.color(gem).darker());
                layer.setStroke(Color.color(0, 0, 0, 0.45));
                layers.getChildren().add(layer);
            }
            chip.relocate(0, top);
        } else {
            chip.relocate(0, 0);
        }
        layoutBadges();
    }

    /** Marks tokens being taken. */
    void setSelected(int selected) {
        setMark(selected, "+");
    }

    /** Marks tokens being given back. */
    void setReturned(int returned) {
        setMark(returned, "−");
    }

    private void setMark(int n, String sign) {
        mark.setVisible(n > 0);
        mark.setText(sign + n);
        pseudoClassStateChanged(SELECTED, n > 0);
    }

    private void layoutBadges() {
        double chipY = chip.getLayoutY();
        badge.relocate(diameter - 18, chipY + diameter - 16);
        mark.relocate(-4, chipY - 4);
    }
}
