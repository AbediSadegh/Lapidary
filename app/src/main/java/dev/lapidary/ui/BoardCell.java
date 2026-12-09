package dev.lapidary.ui;

import dev.lapidary.duel.Token;
import javafx.animation.FadeTransition;
import javafx.animation.ScaleTransition;
import javafx.scene.Node;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

/** One of the 25 places of the duel board: an empty socket or a token. Fixed size. */
final class BoardCell extends StackPane {

    private final int index;
    private final double size;
    private Token token;
    private Node chip;

    BoardCell(int index, double size) {
        this.index = index;
        this.size = size;
        getStyleClass().add("board-cell");
        setMinSize(size, size);
        setPrefSize(size, size);
        setMaxSize(size, size);
        Circle socket = new Circle(size / 2 - 2, Color.color(0, 0, 0, 0.32));
        socket.setStroke(Color.color(1, 0.85, 0.55, 0.22));
        socket.setStrokeWidth(1.5);
        getChildren().add(socket);
    }

    int index() {
        return index;
    }

    Token token() {
        return token;
    }

    /** The token node, for flights. */
    Node chipNode() {
        return chip == null ? this : chip;
    }

    void setToken(Token next, boolean animate) {
        if (next == token) {
            return;
        }
        if (chip != null) {
            getChildren().remove(chip);
            chip = null;
        }
        token = next;
        if (next != null) {
            chip = DuelPieces.token(next, size * 0.82);
            chip.setMouseTransparent(true);
            getChildren().add(chip);
            if (animate) {
                chip.setOpacity(0);
                chip.setScaleX(0.4);
                chip.setScaleY(0.4);
                FadeTransition fade = new FadeTransition(Duration.millis(240), chip);
                fade.setToValue(1);
                ScaleTransition grow = new ScaleTransition(Duration.millis(300), chip);
                grow.setToX(1);
                grow.setToY(1);
                fade.play();
                grow.play();
            }
        }
        setState("filled", next != null);
    }

    void setClickable(boolean on) {
        setState("clickable", on);
    }

    void setPicked(boolean on) {
        setState("picked", on);
    }

    /** Marks a cell that would complete the current choice. */
    void setHinted(boolean on) {
        setState("hinted", on);
    }

    private void setState(String styleClass, boolean on) {
        if (on && !getStyleClass().contains(styleClass)) {
            getStyleClass().add(styleClass);
        } else if (!on) {
            getStyleClass().remove(styleClass);
        }
    }
}
