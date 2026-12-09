package dev.lapidary.ui;

import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Polygon;
import javafx.scene.paint.Color;
import javafx.scene.layout.Region;
import javafx.scene.layout.Pane;
import javafx.scene.layout.HBox;
import javafx.geometry.Insets;
import dev.lapidary.core.Card;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

/**
 * A fixed-size place on the table that holds a card, a card back or nothing. Swapping what it
 * shows never changes its size, and an unchanged card keeps its node, so hover state and layout
 * stay put while the game goes on.
 */
final class CardSlot extends StackPane {

    private final StackPane placeholder = new StackPane();
    private final HBox garrison = new HBox(2);
    private Color garrisonColor;
    private int garrisonCount;
    private CardView view;
    private int backTier;
    private Node actions;

    CardSlot(String emptyCaption) {
        getStyleClass().add("card-slot");
        setMinSize(CardView.WIDTH, CardView.HEIGHT);
        setPrefSize(CardView.WIDTH, CardView.HEIGHT);
        setMaxSize(CardView.WIDTH, CardView.HEIGHT);
        placeholder.getStyleClass().add("card-placeholder");
        if (emptyCaption != null) {
            Label caption = new Label(emptyCaption);
            caption.getStyleClass().add("placeholder-caption");
            caption.setWrapText(true);
            caption.setAlignment(Pos.CENTER);
            placeholder.getChildren().add(caption);
        }
        getChildren().add(placeholder);
        garrison.getStyleClass().add("garrison");
        garrison.setMouseTransparent(true);
        garrison.setAlignment(Pos.CENTER);
        garrison.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        garrison.setVisible(false);
        StackPane.setAlignment(garrison, Pos.BOTTOM_CENTER);
        StackPane.setMargin(garrison, new Insets(0, 0, 68, 0));
        getChildren().add(garrison);
    }

    /** Shows {@code count} strongholds of a player on the card; 0 removes them. */
    void setGarrison(Color color, int count) {
        if (count == garrisonCount && (count == 0 || color.equals(garrisonColor))) {
            return;
        }
        garrisonColor = color;
        garrisonCount = count;
        garrison.getChildren().clear();
        for (int i = 0; i < count; i++) {
            garrison.getChildren().add(castle(color, 16));
        }
        garrison.setVisible(count > 0);
        if (count > 0) {
            Effects.pulse(garrison, 1.25);
        }
    }

    /** A small stronghold tower in a player's colour. */
    static Node castle(Color color, double size) {
        double u = size / 8;
        Polygon tower = new Polygon(
                0, 8 * u, 0, 2 * u, u, 2 * u, u, 0, 2.5 * u, 0, 2.5 * u, 2 * u, 3.25 * u, 2 * u, 3.25 * u, 0,
                4.75 * u, 0, 4.75 * u, 2 * u, 5.5 * u, 2 * u, 5.5 * u, 0, 7 * u, 0, 7 * u, 2 * u, 8 * u, 2 * u, 8 * u, 8 * u);
        tower.setFill(color);
        tower.setStroke(Color.color(0, 0, 0, 0.7));
        tower.setStrokeWidth(1);
        Rectangle gate = new Rectangle(3 * u, 5 * u, 2 * u, 3 * u);
        gate.setFill(Color.color(0, 0, 0, 0.55));
        Pane icon = new Pane(tower, gate);
        icon.setMinSize(size, size);
        icon.setMaxSize(size, size);
        return icon;
    }

    /** The face-up card shown, or null. */
    Card card() {
        return view == null ? null : view.card();
    }

    /** The node currently drawn: the card or the placeholder. */
    Node face() {
        return view != null ? view : placeholder;
    }

    /** Shows a face-up card, or the empty placeholder when {@code card} is null. */
    void show(Card card, boolean animate) {
        if (card == null) {
            clear();
            return;
        }
        if (view != null && card.equals(view.card())) {
            return;
        }
        replace(CardView.faceUp(card), animate);
    }

    /** Shows a card back; {@code remaining} is displayed when not negative. */
    void showBack(int tier, int remaining, boolean animate) {
        showBack(tier, remaining, animate, false);
    }

    /** Shows the back of a base or Orient card. */
    void showBack(int tier, int remaining, boolean animate, boolean orient) {
        if (view != null && view.card() == null && backTier == tier) {
            view.setRemaining(remaining);
            return;
        }
        backTier = tier;
        replace(CardView.faceDown(tier, remaining, orient), animate);
    }

    void clear() {
        if (view != null) {
            getChildren().remove(view);
            view = null;
            backTier = 0;
        }
        placeholder.setVisible(true);
        clearActions();
    }

    void setInteractive(boolean interactive) {
        setStyleState("interactive", interactive && view != null);
    }

    /** Marks a card an opponent's strongholds protect. */
    void setBlocked(boolean blocked) {
        setStyleState("blocked", blocked && view != null);
    }

    void setAffordable(boolean affordable) {
        setStyleState("affordable", affordable && view != null);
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

    boolean hasActions() {
        return actions != null;
    }

    private void replace(CardView next, boolean animate) {
        clearActions();
        if (view != null) {
            getChildren().remove(view);
        }
        view = next;
        placeholder.setVisible(false);
        getChildren().add(1, next);
        if (animate) {
            next.setScaleX(0.05);
            next.setOpacity(0.2);
            ScaleTransition flip = new ScaleTransition(Duration.millis(320), next);
            flip.setToX(1);
            FadeTransition fade = new FadeTransition(Duration.millis(320), next);
            fade.setToValue(1);
            new ParallelTransition(flip, fade).play();
        }
    }

    private void setStyleState(String styleClass, boolean on) {
        if (on && !getStyleClass().contains(styleClass)) {
            getStyleClass().add(styleClass);
        } else if (!on) {
            getStyleClass().remove(styleClass);
        }
    }
}
