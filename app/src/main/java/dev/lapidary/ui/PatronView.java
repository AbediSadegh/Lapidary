package dev.lapidary.ui;

import dev.lapidary.core.Gem;
import dev.lapidary.core.Patron;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/**
 * A patron tile: a framed portrait, the card bonuses the patron asks for and the prestige the
 * visit is worth. Always {@link #SIZE} square; drawn with absolute positions.
 */
final class PatronView extends Pane {

    static final double SIZE = 104;

    private static final Color[] BACKDROPS = {
        Color.web("#6d2b45"), Color.web("#24496b"), Color.web("#2f5d3b"), Color.web("#6b4a1e"), Color.web("#4b2e6b")
    };

    private final Patron patron;

    PatronView(Patron patron) {
        this.patron = patron;
        getStyleClass().add("patron");
        setMinSize(SIZE, SIZE);
        setPrefSize(SIZE, SIZE);
        setMaxSize(SIZE, SIZE);

        Rectangle tile = new Rectangle(SIZE, SIZE);
        tile.setArcWidth(14);
        tile.setArcHeight(14);
        tile.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#f7ead0")), new Stop(1, Color.web("#d6bb86"))));
        tile.setStroke(Color.web("#8a6427"));
        tile.setStrokeWidth(2.5);
        getChildren().add(tile);

        getChildren().add(portrait(patron.id(), 66, 44));

        double y = 7;
        for (Gem gem : Gem.COLORS) {
            int n = patron.requirement().get(gem);
            if (n > 0) {
                Node chip = requirementChip(gem, n);
                chip.relocate(7, y);
                getChildren().add(chip);
                y += 26;
            }
        }

        Node seal = seal(patron.points());
        seal.relocate(SIZE - 29, 4);
        getChildren().add(seal);

        Label name = new Label(patron.name());
        name.getStyleClass().add("patron-name");
        name.setTextOverrun(OverrunStyle.ELLIPSIS);
        name.setAlignment(Pos.CENTER);
        name.setMinSize(SIZE - 6, 18);
        name.setMaxSize(SIZE - 6, 18);
        name.relocate(3, SIZE - 21);
        getChildren().add(name);

        Tooltip.install(this, new Tooltip(patron.name() + "\nVisits a player whose cards provide "
                + patron.requirement().describe() + ".\nWorth " + patron.points() + " prestige."));
    }

    Patron patron() {
        return patron;
    }

    private static Node portrait(int id, double cx, double cy) {
        double rx = 29;
        double ry = 35;
        Color backdrop = BACKDROPS[id % BACKDROPS.length];
        Ellipse frame = new Ellipse(cx, cy, rx + 2.5, ry + 2.5);
        frame.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#ffe79a")), new Stop(1, Color.web("#a8771f"))));
        Ellipse field = new Ellipse(cx, cy, rx, ry);
        field.setFill(new RadialGradient(0, 0, 0.5, 0.35, 0.7, true, CycleMethod.NO_CYCLE,
                new Stop(0, backdrop.interpolate(Color.WHITE, 0.35)), new Stop(1, backdrop.interpolate(Color.BLACK, 0.3))));

        Color silhouette = Color.web("#1d140e");
        Ellipse shoulders = new Ellipse(cx, cy + 34, 25, 20);
        shoulders.setFill(silhouette);
        Rectangle neck = new Rectangle(cx - 4, cy + 4, 8, 10);
        neck.setFill(silhouette);
        Circle head = new Circle(cx, cy - 4, 11.5, silhouette);
        Node hat = headwear(id, cx, cy - 4, silhouette);
        Pane bust = new Pane(shoulders, neck, head, hat);
        bust.setClip(new Ellipse(cx, cy, rx, ry));
        Pane portrait = new Pane(frame, field, bust);
        portrait.setMouseTransparent(true);
        return portrait;
    }

    private static Node headwear(int id, double cx, double headY, Color fill) {
        return switch (id % 4) {
            case 0 -> { // crown
                Polygon crown = new Polygon(cx - 11, headY - 6, cx - 12, headY - 18, cx - 6, headY - 11,
                        cx, headY - 21, cx + 6, headY - 11, cx + 12, headY - 18, cx + 11, headY - 6);
                crown.setFill(Color.web("#e9c25a"));
                crown.setStroke(fill);
                yield crown;
            }
            case 1 -> { // broad-brimmed hat with a feather
                Ellipse brim = new Ellipse(cx, headY - 8, 19, 4.5);
                brim.setFill(fill);
                Rectangle crownPart = new Rectangle(cx - 9, headY - 20, 18, 13);
                crownPart.setArcWidth(8);
                crownPart.setArcHeight(8);
                crownPart.setFill(fill);
                Ellipse feather = new Ellipse(cx + 12, headY - 22, 3.5, 11);
                feather.setRotate(35);
                feather.setFill(Color.web("#f2efe6"));
                yield new Pane(feather, crownPart, brim);
            }
            case 2 -> { // hood
                Arc hood = new Arc(cx, headY + 2, 16, 19, 0, 180);
                hood.setType(ArcType.CHORD);
                hood.setFill(fill);
                Ellipse face = new Ellipse(cx, headY + 1, 8, 10);
                face.setFill(fill.interpolate(Color.WHITE, 0.12));
                yield new Pane(hood, face);
            }
            default -> { // tall cap with a jewel
                Polygon cap = new Polygon(cx - 10, headY - 7, cx - 7, headY - 24, cx + 7, headY - 24, cx + 10, headY - 7);
                cap.setFill(fill);
                Circle jewel = new Circle(cx, headY - 15, 3, Color.web("#e9c25a"));
                yield new Pane(cap, jewel);
            }
        };
    }

    private static Node requirementChip(Gem gem, int n) {
        Rectangle box = new Rectangle(20, 24, Theme.color(gem));
        box.setArcWidth(6);
        box.setArcHeight(6);
        box.setStroke(gem == Gem.BLACK ? Color.web("#9a92a3") : Color.color(0, 0, 0, 0.55));
        Label label = new Label(Integer.toString(n));
        label.setFont(Font.font("System", FontWeight.BOLD, 14));
        label.setTextFill(Theme.ink(gem));
        StackPane chip = new StackPane(box, label);
        chip.setMinSize(20, 24);
        chip.setMaxSize(20, 24);
        return chip;
    }

    private static Node seal(int points) {
        Circle wax = new Circle(12, 12, 11.5);
        wax.setFill(new RadialGradient(0, 0, 0.35, 0.3, 0.8, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#e0524a")), new Stop(1, Color.web("#6e1412"))));
        wax.setStroke(Color.web("#4a0c0b"));
        Label number = new Label(Integer.toString(points));
        number.setFont(Font.font("Georgia", FontWeight.BOLD, 14));
        number.setTextFill(Color.web("#fff1e6"));
        number.setAlignment(Pos.CENTER);
        number.setMinSize(24, 24);
        number.setMaxSize(24, 24);
        Pane seal = new Pane(wax, number);
        seal.setMinSize(24, 24);
        seal.setMaxSize(24, 24);
        return seal;
    }
}
