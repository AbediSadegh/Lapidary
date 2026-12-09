package dev.lapidary.ui;

import javafx.animation.FadeTransition;
import javafx.animation.ScaleTransition;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

import java.util.function.Supplier;

/**
 * A fixed-size place for a duel card, royal or deck. An unchanged card keeps its node; the slot
 * never changes size. With a scale below 1 it shows a miniature of the card.
 */
final class DuelSlot extends StackPane {

    private final double scale;
    private final StackPane placeholder = new StackPane();
    private DuelCardView view;
    private Node actions;

    DuelSlot(double width, double height, double scale, String caption) {
        this.scale = scale;
        getStyleClass().add("card-slot");
        setMinSize(width, height);
        setPrefSize(width, height);
        setMaxSize(width, height);
        placeholder.getStyleClass().add("card-placeholder");
        placeholder.setMinSize(width, height);
        placeholder.setMaxSize(width, height);
        if (caption != null) {
            Label text = new Label(caption);
            text.getStyleClass().add("placeholder-caption");
            text.setWrapText(true);
            text.setAlignment(Pos.CENTER);
            placeholder.getChildren().add(text);
        }
        getChildren().add(placeholder);
    }

    /** Shows the card with this key, building it only when it changed. */
    void show(String key, Supplier<DuelCardView> factory, boolean animate) {
        if (view != null && view.key().equals(key)) {
            return;
        }
        DuelCardView next = factory.get();
        next.setScaleX(scale);
        next.setScaleY(scale);
        if (view != null) {
            getChildren().remove(view);
        }
        view = next;
        getChildren().add(next);
        placeholder.setVisible(false);
        if (animate) {
            next.setOpacity(0);
            FadeTransition fade = new FadeTransition(Duration.millis(260), next);
            fade.setToValue(1);
            ScaleTransition grow = new ScaleTransition(Duration.millis(260), next);
            next.setScaleX(scale * 0.85);
            next.setScaleY(scale * 0.85);
            grow.setToX(scale);
            grow.setToY(scale);
            fade.play();
            grow.play();
        }
    }

    /** Shows a deck back and keeps its counter current. */
    void showBack(String key, Supplier<DuelCardView> factory, int remaining) {
        show(key, factory, false);
        view.setRemaining(remaining);
    }

    void clear() {
        if (view != null) {
            getChildren().remove(view);
            view = null;
        }
        placeholder.setVisible(true);
        setInteractive(false);
        setAffordable(false);
        setSelected(false);
    }

    /** Shows an overlay with choices on top of the card. */
    void setActions(Node overlay) {
        clearActions();
        actions = overlay;
        getChildren().add(overlay);
        FadeTransition fade = new FadeTransition(Duration.millis(140), overlay);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.play();
    }

    void clearActions() {
        if (actions != null) {
            getChildren().remove(actions);
            actions = null;
        }
    }

    String key() {
        return view == null ? null : view.key();
    }

    boolean isEmpty() {
        return view == null;
    }

    void setInteractive(boolean on) {
        state("interactive", on && view != null);
    }

    void setAffordable(boolean on) {
        state("affordable", on && view != null);
    }

    void setSelected(boolean on) {
        state("chosen", on && view != null);
    }

    private void state(String styleClass, boolean on) {
        if (on && !getStyleClass().contains(styleClass)) {
            getStyleClass().add(styleClass);
        } else if (!on) {
            getStyleClass().remove(styleClass);
        }
    }
}
