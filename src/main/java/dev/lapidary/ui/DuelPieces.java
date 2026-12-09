package dev.lapidary.ui;

import dev.lapidary.duel.Token;
import dev.lapidary.duel.Tokens;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/** Drawings of the duel's pieces: tokens, privileges, crowns and cost chips. */
final class DuelPieces {

    static final Color PEARL = Color.web("#f3e6ee");
    static final Color GLASS = Color.web("#6fd0c4");

    private DuelPieces() {
    }

    /** The colour a token kind is drawn in. */
    static Color color(Token token) {
        return switch (token) {
            case PEARL -> PEARL;
            case GLASS -> GLASS;
            default -> Theme.color(token.gem());
        };
    }

    /** Text colour on a chip of that kind. */
    static Color ink(Token token) {
        return switch (token) {
            case PEARL, GLASS, WHITE, GOLD -> Color.web("#1c1712");
            default -> Theme.ink(token.gem());
        };
    }

    /** A token chip. */
    static Pane token(Token token, double diameter) {
        return switch (token) {
            case PEARL -> pearl(diameter);
            case GLASS -> glass(diameter);
            default -> TokenView.chip(token.gem(), diameter);
        };
    }

    private static Pane pearl(double d) {
        double r = d / 2;
        Circle base = new Circle(r, r, r * 0.92);
        base.setFill(new RadialGradient(0, 0, 0.36, 0.32, 0.75, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.WHITE), new Stop(0.45, PEARL), new Stop(0.85, Color.web("#c7aebd")),
                new Stop(1, Color.web("#8f7484"))));
        base.setStroke(Color.color(0, 0, 0, 0.45));
        base.setEffect(new DropShadow(r * 0.3, Color.color(0, 0, 0, 0.45)));
        Circle glint = new Circle(r * 0.7, r * 0.62, r * 0.16, Color.color(1, 1, 1, 0.9));
        return fixed(new Pane(base, glint), d);
    }

    private static Pane glass(double d) {
        double r = d / 2;
        Polygon hex = Theme.regular(6, r * 0.95, 0);
        hex.setTranslateX(r);
        hex.setTranslateY(r);
        hex.setFill(new RadialGradient(0, 0, 0.4, 0.35, 0.8, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#e8fffb", 0.95)), new Stop(0.6, GLASS.deriveColor(0, 1, 1, 0.85)),
                new Stop(1, Color.web("#1f6e66"))));
        hex.setStroke(Color.web("#0f3f3a"));
        hex.setStrokeWidth(Math.max(1, r * 0.08));
        hex.setEffect(new DropShadow(r * 0.3, Color.color(0, 0, 0, 0.45)));
        // A small bottle: the counterfeiters' glassware.
        double u = r / 6;
        Polygon bottle = new Polygon(
                r - u, r - 4 * u, r + u, r - 4 * u, r + u, r - 2 * u, r + 2.5 * u, r,
                r + 2.5 * u, r + 3.5 * u, r - 2.5 * u, r + 3.5 * u, r - 2.5 * u, r, r - u, r - 2 * u);
        bottle.setFill(Color.color(1, 1, 1, 0.55));
        bottle.setStroke(Color.color(0.05, 0.25, 0.22, 0.8));
        return fixed(new Pane(hex, bottle), d);
    }

    /** A privilege scroll. */
    static Pane privilege(double size) {
        double w = size;
        double h = size * 0.72;
        Rectangle sheet = new Rectangle(w * 0.12, h * 0.12, w * 0.76, h * 0.76);
        sheet.setArcWidth(4);
        sheet.setArcHeight(4);
        sheet.setFill(Color.web("#f1dfb2"));
        sheet.setStroke(Color.web("#7a5226"));
        Rectangle top = new Rectangle(0, 0, w, h * 0.2);
        top.setArcWidth(h * 0.2);
        top.setArcHeight(h * 0.2);
        top.setFill(Color.web("#d7b478"));
        top.setStroke(Color.web("#7a5226"));
        Rectangle bottom = new Rectangle(0, h * 0.8, w, h * 0.2);
        bottom.setArcWidth(h * 0.2);
        bottom.setArcHeight(h * 0.2);
        bottom.setFill(Color.web("#d7b478"));
        bottom.setStroke(Color.web("#7a5226"));
        Circle seal = new Circle(w * 0.5, h * 0.55, h * 0.17, Color.web("#b3261e"));
        seal.setStroke(Color.web("#5e0f0b"));
        Pane scroll = new Pane(sheet, top, bottom, seal);
        scroll.setEffect(new DropShadow(3, Color.color(0, 0, 0, 0.5)));
        scroll.setMinSize(w, h);
        scroll.setPrefSize(w, h);
        scroll.setMaxSize(w, h);
        return scroll;
    }

    /** A gold crown. */
    static Pane crown(double size) {
        double u = size / 10;
        Polygon crown = new Polygon(
                u, 8 * u, 0, 2.5 * u, 3 * u, 5 * u, 5 * u, 0.5 * u, 7 * u, 5 * u, 10 * u, 2.5 * u, 9 * u, 8 * u);
        crown.setFill(Color.web("#ffd36b"));
        crown.setStroke(Color.web("#7a5410"));
        crown.setStrokeWidth(Math.max(0.8, u * 0.6));
        Rectangle band = new Rectangle(u, 8 * u, 8 * u, 1.6 * u);
        band.setFill(Color.web("#e0a82e"));
        band.setStroke(Color.web("#7a5410"));
        band.setStrokeWidth(Math.max(0.8, u * 0.5));
        return fixed(new Pane(crown, band), size);
    }

    /** A cost circle with a number. */
    static StackPane costChip(Token token, int n, double size) {
        Circle circle = new Circle(size / 2, color(token));
        circle.setStroke(token == Token.BLACK ? Color.web("#9a92a3") : Color.color(0, 0, 0, 0.6));
        circle.setStrokeWidth(1.2);
        Label number = new Label(Integer.toString(n));
        number.setFont(Font.font("System", FontWeight.BOLD, size * 0.62));
        number.setTextFill(ink(token));
        StackPane chip = new StackPane(circle, number);
        chip.setMinSize(size, size);
        chip.setMaxSize(size, size);
        return chip;
    }

    /** Chips for every kind in a set of tokens, in token order. */
    static HBox chips(Tokens tokens, double size) {
        HBox row = new HBox(2);
        row.setAlignment(Pos.CENTER);
        for (Token t : Token.values()) {
            if (tokens.get(t) > 0) {
                row.getChildren().add(costChip(t, tokens.get(t), size));
            }
        }
        return row;
    }

    private static Pane fixed(Pane pane, double size) {
        pane.setMinSize(size, size);
        pane.setPrefSize(size, size);
        pane.setMaxSize(size, size);
        return pane;
    }
}
