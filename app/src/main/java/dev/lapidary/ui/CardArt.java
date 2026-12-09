package dev.lapidary.ui;

import dev.lapidary.core.Card;
import dev.lapidary.core.CardKind;
import dev.lapidary.core.Gem;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;

import java.util.Random;

/**
 * Procedural card illustrations, deterministic per card: a mountain mine for tier I, a cutter's
 * workshop gear for tier II and a palace skyline for tier III, all tinted with the card's gem
 * colour.
 */
final class CardArt {

    private CardArt() {
    }

    static Pane scene(Card card, double w, double h) {
        Pane pane = new Pane();
        pane.setMinSize(w, h);
        pane.setPrefSize(w, h);
        pane.setMaxSize(w, h);
        pane.setMouseTransparent(true);
        Random rnd = new Random(card.id() * 7919L + 17);
        Color base = tint(card);
        Color light = base.interpolate(Color.WHITE, 0.6);
        Color dark = base.interpolate(Color.web("#0b0910"), 0.55);
        if (card.isOrient()) {
            harbour(pane, rnd, w, h, light, dark, card.tier());
        } else {
            switch (card.tier()) {
                case 1 -> mine(pane, rnd, w, h, light, dark);
                case 2 -> workshop(pane, rnd, w, h, light, dark);
                default -> palace(pane, rnd, w, h, light, dark);
            }
        }
        for (int i = 0; i < 3 + card.tier(); i++) {
            double r = 2 + rnd.nextDouble() * 3;
            pane.getChildren().add(Theme.sparkle(6 + rnd.nextDouble() * (w - 12), 4 + rnd.nextDouble() * (h * 0.55),
                    r, Color.color(1, 1, 1, 0.55 + rnd.nextDouble() * 0.4)));
        }
        Rectangle clip = new Rectangle(w, h);
        pane.setClip(clip);
        return pane;
    }

    /** The colour a card is drawn in: its bonus, or gold and opal for the colourless Orient cards. */
    static Color tint(Card card) {
        if (card.bonus() != null) {
            return Theme.color(card.bonus());
        }
        return card.kind() == CardKind.DOUBLE_GOLD ? Theme.color(Gem.GOLD) : Color.web("#b9a6e0");
    }

    /** An eastern harbour: tiered roofs, paper lanterns and, from tier II, a moon over the water. */
    private static void harbour(Pane pane, Random rnd, double w, double h, Color light, Color dark, int tier) {
        if (tier >= 2) {
            Circle moon = new Circle(w * (0.2 + rnd.nextDouble() * 0.6), h * 0.22, h * 0.13, withAlpha(light, 0.55));
            pane.getChildren().add(moon);
        }
        Rectangle water = new Rectangle(0, h * 0.8, w, h * 0.2);
        water.setFill(withAlpha(dark, 0.9));
        pane.getChildren().add(water);
        // A pagoda with one roof per tier, plus one.
        double cx = w * (0.4 + rnd.nextDouble() * 0.2);
        double y = h * 0.8;
        double width = w * 0.36;
        for (int level = 0; level <= tier; level++) {
            double storey = h * 0.13;
            Rectangle wall = new Rectangle(cx - width * 0.35, y - storey, width * 0.7, storey);
            wall.setFill(withAlpha(dark, 0.95));
            Polygon roof = new Polygon(cx - width / 2 - 4, y - storey + 2, cx + width / 2 + 4, y - storey + 2,
                    cx + width * 0.3, y - storey - h * 0.06, cx - width * 0.3, y - storey - h * 0.06);
            roof.setFill(withAlpha(light, 0.92));
            pane.getChildren().addAll(wall, roof);
            y -= storey + h * 0.05;
            width *= 0.8;
        }
        Polygon spire = new Polygon(cx - 2, y, cx + 2, y, cx, y - h * 0.08);
        spire.setFill(withAlpha(light, 0.92));
        pane.getChildren().add(spire);
        // Lanterns on a string.
        double lineY = h * 0.12 + rnd.nextDouble() * h * 0.08;
        Line string = new Line(0, lineY, w, lineY + 6);
        string.setStroke(Color.color(0, 0, 0, 0.45));
        pane.getChildren().add(string);
        for (int i = 0; i < 4; i++) {
            double x = w * (0.12 + i * 0.25);
            Ellipse lantern = new Ellipse(x, lineY + 7 + i * 1.5, 4.5, 6);
            lantern.setFill(Color.web("#ff9a3c"));
            lantern.setStroke(Color.web("#8a2c10"));
            pane.getChildren().add(lantern);
        }
    }

    private static void mine(Pane pane, Random rnd, double w, double h, Color light, Color dark) {
        pane.getChildren().add(ridge(rnd, w, h, h * 0.25, h * 0.6, withAlpha(light, 0.35)));
        Polygon front = ridge(rnd, w, h, h * 0.45, h * 0.8, withAlpha(dark, 0.75));
        pane.getChildren().add(front);
        // A mine entrance with timber frame.
        double x = w * (0.25 + rnd.nextDouble() * 0.45);
        double y = h * 0.72;
        Arc entrance = new Arc(x, y + 10, 9, 10, 0, 180);
        entrance.setType(ArcType.ROUND);
        entrance.setFill(Color.color(0, 0, 0, 0.75));
        entrance.setStroke(Color.web("#a0743f"));
        entrance.setStrokeWidth(2);
        pane.getChildren().add(entrance);
        // Gems embedded in the rock.
        for (int i = 0; i < 4; i++) {
            Polygon crystal = Theme.regular(rnd.nextBoolean() ? 6 : 4, 2.5 + rnd.nextDouble() * 2.5, rnd.nextDouble());
            crystal.setTranslateX(rnd.nextDouble() * w);
            crystal.setTranslateY(h * (0.7 + rnd.nextDouble() * 0.25));
            crystal.setFill(light);
            crystal.setOpacity(0.85);
            pane.getChildren().add(crystal);
        }
    }

    private static Polygon ridge(Random rnd, double w, double h, double minY, double maxY, Color fill) {
        Polygon p = new Polygon(0, h);
        int peaks = 3 + rnd.nextInt(3);
        for (int i = 0; i <= peaks * 2; i++) {
            double x = w * i / (peaks * 2.0);
            double y = i % 2 == 1 ? minY + rnd.nextDouble() * (maxY - minY) * 0.5 : maxY - rnd.nextDouble() * (maxY - minY) * 0.3;
            p.getPoints().addAll(x, y);
        }
        p.getPoints().addAll(w, h);
        p.setFill(fill);
        return p;
    }

    private static void workshop(Pane pane, Random rnd, double w, double h, Color light, Color dark) {
        double cx = w * (0.55 + rnd.nextDouble() * 0.2);
        double cy = h * 0.55;
        pane.getChildren().add(gear(cx, cy, h * 0.33, 10 + rnd.nextInt(4), withAlpha(light, 0.4), rnd.nextDouble() * 30));
        pane.getChildren().add(gear(cx - h * 0.42, cy + h * 0.22, h * 0.19, 8, withAlpha(dark, 0.7), rnd.nextDouble() * 30));
        // Workbench.
        Rectangle bench = new Rectangle(0, h * 0.84, w, h * 0.16);
        bench.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#7a5532")), new Stop(1, Color.web("#3d2814"))));
        pane.getChildren().add(bench);
        Polygon cutGem = Theme.regular(6, 6, 0);
        cutGem.setTranslateX(w * 0.25 + rnd.nextDouble() * w * 0.4);
        cutGem.setTranslateY(h * 0.8);
        cutGem.setFill(light);
        cutGem.setStroke(dark);
        pane.getChildren().add(cutGem);
    }

    private static Polygon gear(double cx, double cy, double r, int teeth, Color fill, double rotation) {
        Polygon p = new Polygon();
        for (int i = 0; i < teeth * 4; i++) {
            double a = Math.toRadians(rotation) + 2 * Math.PI * i / (teeth * 4);
            double rr = (i % 4 == 0 || i % 4 == 1) ? r : r * 0.8;
            p.getPoints().addAll(cx + rr * Math.cos(a), cy + rr * Math.sin(a));
        }
        p.setFill(fill);
        p.setStroke(Color.color(0, 0, 0, 0.25));
        return p;
    }

    private static void palace(Pane pane, Random rnd, double w, double h, Color light, Color dark) {
        // Rays of light behind the palace.
        for (int i = 0; i < 9; i++) {
            double a = Math.PI + Math.PI * (i + 0.5) / 9;
            Polygon ray = new Polygon(w / 2, h * 0.75,
                    w / 2 + h * 1.2 * Math.cos(a - 0.06), h * 0.75 + h * 1.2 * Math.sin(a - 0.06),
                    w / 2 + h * 1.2 * Math.cos(a + 0.06), h * 0.75 + h * 1.2 * Math.sin(a + 0.06));
            ray.setFill(withAlpha(light, 0.16));
            pane.getChildren().add(ray);
        }
        Color wall = withAlpha(dark, 0.85);
        double baseY = h * 0.86;
        // Central dome and hall.
        double hallW = w * 0.42;
        Rectangle hall = new Rectangle(w / 2 - hallW / 2, baseY - h * 0.32, hallW, h * 0.32);
        hall.setFill(wall);
        Arc dome = new Arc(w / 2, baseY - h * 0.32, hallW * 0.36, h * 0.2, 0, 180);
        dome.setType(ArcType.ROUND);
        dome.setFill(withAlpha(light, 0.9));
        pane.getChildren().addAll(hall, dome);
        // Towers with pointed roofs.
        for (int side = -1; side <= 1; side += 2) {
            double tw = w * 0.13;
            double th = h * (0.42 + rnd.nextDouble() * 0.12);
            double tx = w / 2 + side * (hallW / 2 + tw * 0.2) - tw / 2;
            Rectangle tower = new Rectangle(tx, baseY - th, tw, th);
            tower.setFill(wall);
            Polygon roof = new Polygon(tx - 2, baseY - th, tx + tw + 2, baseY - th, tx + tw / 2, baseY - th - h * 0.16);
            roof.setFill(withAlpha(light, 0.9));
            pane.getChildren().addAll(tower, roof);
        }
        // Lit windows.
        for (int i = 0; i < 5; i++) {
            Rectangle window = new Rectangle(w / 2 - hallW * 0.36 + i * hallW * 0.16, baseY - h * 0.22, 3, 6);
            window.setArcWidth(3);
            window.setArcHeight(3);
            window.setFill(Color.web("#ffe9a8"));
            pane.getChildren().add(window);
        }
        Circle finial = new Circle(w / 2, baseY - h * 0.53, 2.2, Color.web("#ffe9a8"));
        pane.getChildren().add(finial);
        Rectangle ground = new Rectangle(0, baseY, w, h - baseY);
        ground.setFill(withAlpha(dark, 0.95));
        pane.getChildren().add(ground);
    }

    private static Color withAlpha(Color c, double alpha) {
        return Color.color(c.getRed(), c.getGreen(), c.getBlue(), alpha);
    }
}
