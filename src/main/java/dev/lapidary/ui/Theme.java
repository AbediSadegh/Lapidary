package dev.lapidary.ui;

import dev.lapidary.core.Gem;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Paint;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Shape;

/**
 * Colours and procedurally drawn gem shapes. Every gem has its own cut, so colours can be told
 * apart by shape as well: a round brilliant diamond, a cushion sapphire, a step-cut emerald, a
 * trillion ruby, an onyx cabochon and a gold coin.
 */
final class Theme {

    /** One colour per seat, distinct from the gem colours. */
    private static final Color[] SEAT_COLORS = {
        Color.web("#4fc3c7"), Color.web("#b388ff"), Color.web("#ffb74d"), Color.web("#f06292")
    };

    private Theme() {
    }

    static Color color(Gem gem) {
        return switch (gem) {
            case WHITE -> Color.web("#eef2f7");
            case BLUE -> Color.web("#2f6fd6");
            case GREEN -> Color.web("#2f9e62");
            case RED -> Color.web("#d2423f");
            case BLACK -> Color.web("#3b3640");
            case GOLD -> Color.web("#e9b72c");
        };
    }

    /** Text colour readable on top of {@link #color(Gem)}. */
    static Color ink(Gem gem) {
        return gem == Gem.WHITE || gem == Gem.GOLD ? Color.web("#1d1b22") : Color.WHITE;
    }

    static Color seatColor(int seat) {
        return SEAT_COLORS[seat % SEAT_COLORS.length];
    }

    static String hex(Color c) {
        return String.format("#%02x%02x%02x",
                (int) Math.round(c.getRed() * 255), (int) Math.round(c.getGreen() * 255),
                (int) Math.round(c.getBlue() * 255));
    }

    /** A CSS colour including its opacity. */
    static String rgba(Color c) {
        return String.format(java.util.Locale.ROOT, "rgba(%d,%d,%d,%.3f)",
                (int) Math.round(c.getRed() * 255), (int) Math.round(c.getGreen() * 255),
                (int) Math.round(c.getBlue() * 255), c.getOpacity());
    }

    /** The precious-metal frame of a card: bronze, silver or gold by tier. */
    static Paint tierMetal(int tier) {
        String[] stops = switch (tier) {
            case 1 -> new String[] {"#d79b5d", "#8a5428", "#c8874a"};
            case 2 -> new String[] {"#f1f4f8", "#8c939c", "#d7dce2"};
            default -> new String[] {"#ffe79a", "#a8771f", "#f2c95a"};
        };
        return new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web(stops[0])), new Stop(0.55, Color.web(stops[1])), new Stop(1, Color.web(stops[2])));
    }

    /** The red lacquer and gold frame of an Orient card. */
    static Paint lacquer(int tier) {
        String edge = switch (tier) {
            case 1 -> "#d79b5d";
            case 2 -> "#e3e7ee";
            default -> "#ffe79a";
        };
        return new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web(edge)), new Stop(0.25, Color.web("#b3261e")), new Stop(0.75, Color.web("#5e0f0b")),
                new Stop(1, Color.web(edge)));
    }

    static Paint cardBackground(Gem gem) {
        return cardBackground(color(gem));
    }

    static Paint cardBackground(Color base) {
        boolean pale = base.getBrightness() > 0.9 && base.getSaturation() < 0.15;
        Color top = base.interpolate(Color.WHITE, pale ? 0.1 : 0.35);
        Color bottom = base.interpolate(Color.web("#120f16"), pale ? 0.35 : 0.45);
        return new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE, new Stop(0, top), new Stop(1, bottom));
    }

    /** A gem of the given colour, centred in a square of {@code size}. */
    static Node gem(Gem gem, double size) {
        Group shape = switch (gem) {
            case WHITE -> brilliant(size / 2);
            case BLUE -> cushion(size / 2);
            case GREEN -> stepCut(size / 2);
            case RED -> trillion(size / 2);
            case BLACK -> cabochon(size / 2);
            case GOLD -> coin(size / 2);
        };
        shape.setEffect(new DropShadow(Math.max(2, size / 9), Color.color(0, 0, 0, 0.4)));
        StackPane holder = new StackPane(shape);
        holder.setMinSize(size, size);
        holder.setPrefSize(size, size);
        holder.setMaxSize(size, size);
        holder.setMouseTransparent(true);
        return holder;
    }

    private static Paint facet(Color base, double towardWhite) {
        return towardWhite >= 0 ? base.interpolate(Color.WHITE, towardWhite) : base.interpolate(Color.BLACK, -towardWhite);
    }

    private static Group brilliant(double r) {
        Color base = color(Gem.WHITE).interpolate(Color.web("#a9c7e8"), 0.25);
        Polygon outer = regular(8, r, Math.PI / 8);
        Polygon table = regular(8, r * 0.5, Math.PI / 8);
        Group g = new Group(outline(outer, base));
        for (int i = 0; i < 8; i++) {
            double a1 = Math.PI / 8 + 2 * Math.PI * i / 8;
            double a2 = Math.PI / 8 + 2 * Math.PI * (i + 1) / 8;
            Polygon kite = new Polygon(
                    r * Math.cos(a1), r * Math.sin(a1),
                    r * Math.cos(a2), r * Math.sin(a2),
                    r * 0.5 * Math.cos(a2), r * 0.5 * Math.sin(a2),
                    r * 0.5 * Math.cos(a1), r * 0.5 * Math.sin(a1));
            kite.setFill(facet(base, i % 2 == 0 ? 0.55 : -0.12));
            kite.setStroke(Color.web("#7d93ad"));
            kite.setStrokeWidth(Math.max(0.4, r / 30));
            g.getChildren().add(kite);
        }
        table.setFill(facet(base, 0.75));
        table.setStroke(Color.web("#7d93ad"));
        table.setStrokeWidth(Math.max(0.4, r / 30));
        g.getChildren().addAll(table, glint(r));
        return g;
    }

    private static Group cushion(double r) {
        Color base = color(Gem.BLUE);
        Ellipse outer = new Ellipse(r * 0.98, r * 0.84);
        outer.setFill(new RadialGradient(0, 0, -0.25, -0.3, 1.1, true, CycleMethod.NO_CYCLE,
                new Stop(0, base.interpolate(Color.WHITE, 0.55)), new Stop(1, base.darker())));
        outer.setStroke(base.darker().darker());
        outer.setStrokeWidth(Math.max(0.6, r / 18));
        Group g = new Group(outer);
        for (int i = 0; i < 4; i++) {
            double a = Math.PI / 4 + i * Math.PI / 2;
            Line facetLine = new Line(r * 0.45 * Math.cos(a), r * 0.38 * Math.sin(a),
                    r * 0.92 * Math.cos(a), r * 0.78 * Math.sin(a));
            facetLine.setStroke(Color.color(1, 1, 1, 0.45));
            facetLine.setStrokeWidth(Math.max(0.5, r / 25));
            g.getChildren().add(facetLine);
        }
        Ellipse table = new Ellipse(r * 0.5, r * 0.42);
        table.setFill(base.interpolate(Color.WHITE, 0.3));
        table.setStroke(Color.color(1, 1, 1, 0.5));
        table.setStrokeWidth(Math.max(0.5, r / 25));
        g.getChildren().addAll(table, glint(r));
        return g;
    }

    private static Group stepCut(double r) {
        Color base = color(Gem.GREEN);
        double w = r * 0.78;
        double h = r * 0.98;
        Group g = new Group();
        double[] scales = {1.0, 0.74, 0.48};
        double[] shades = {-0.25, 0.15, 0.45};
        for (int i = 0; i < scales.length; i++) {
            double sw = w * scales[i];
            double sh = h * scales[i];
            double c = sw * 0.32;
            Polygon step = new Polygon(-sw + c, -sh, sw - c, -sh, sw, -sh + c, sw, sh - c,
                    sw - c, sh, -sw + c, sh, -sw, sh - c, -sw, -sh + c);
            step.setFill(facet(base, shades[i]));
            step.setStroke(base.darker().darker());
            step.setStrokeWidth(Math.max(0.5, r / 22));
            g.getChildren().add(step);
        }
        g.getChildren().add(glint(r * 0.85));
        return g;
    }

    private static Group trillion(double r) {
        Color base = color(Gem.RED);
        Polygon outer = regular(3, r * 1.02, -Math.PI / 2);
        outer.setTranslateY(r * 0.12);
        outer.setFill(base.darker());
        outer.setStroke(base.darker().darker());
        outer.setStrokeWidth(Math.max(0.6, r / 18));
        outer.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        Group g = new Group(outer);
        Polygon inner = regular(3, r * 0.5, -Math.PI / 2);
        inner.setTranslateY(r * 0.12);
        for (int i = 0; i < 3; i++) {
            double a1 = -Math.PI / 2 + 2 * Math.PI * i / 3;
            double a2 = -Math.PI / 2 + 2 * Math.PI * (i + 1) / 3;
            Polygon side = new Polygon(
                    r * 1.02 * Math.cos(a1), r * 1.02 * Math.sin(a1),
                    r * 1.02 * Math.cos(a2), r * 1.02 * Math.sin(a2),
                    r * 0.5 * Math.cos(a2), r * 0.5 * Math.sin(a2),
                    r * 0.5 * Math.cos(a1), r * 0.5 * Math.sin(a1));
            side.setTranslateY(r * 0.12);
            side.setFill(facet(base, new double[] {0.3, -0.1, 0.05}[i]));
            g.getChildren().add(side);
        }
        inner.setFill(facet(base, 0.45));
        g.getChildren().addAll(inner, glint(r * 0.8));
        return g;
    }

    private static Group cabochon(double r) {
        Circle dome = new Circle(r * 0.92);
        dome.setFill(new RadialGradient(0, 0, -0.3, -0.35, 1.0, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#8c8496")), new Stop(0.45, Color.web("#3b3640")), new Stop(1, Color.web("#0d0b10"))));
        dome.setStroke(Color.web("#a09aa8"));
        dome.setStrokeWidth(Math.max(0.6, r / 16));
        Ellipse shine = new Ellipse(-r * 0.28, -r * 0.36, r * 0.32, r * 0.16);
        shine.setRotate(-30);
        shine.setFill(Color.color(1, 1, 1, 0.55));
        return new Group(dome, shine);
    }

    private static Group coin(double r) {
        Color base = color(Gem.GOLD);
        Circle rim = new Circle(r * 0.95);
        rim.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#fff1b8")), new Stop(0.5, base), new Stop(1, Color.web("#8a6110"))));
        rim.setStroke(Color.web("#7a5408"));
        rim.setStrokeWidth(Math.max(0.6, r / 16));
        Circle face = new Circle(r * 0.72, base.interpolate(Color.WHITE, 0.15));
        face.setStroke(Color.web("#a87a18"));
        face.setStrokeWidth(Math.max(0.5, r / 22));
        Polygon star = new Polygon();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + Math.PI * i / 5;
            double rr = i % 2 == 0 ? r * 0.52 : r * 0.22;
            star.getPoints().addAll(rr * Math.cos(a), rr * Math.sin(a));
        }
        star.setFill(Color.web("#fff6d0"));
        star.setStroke(Color.web("#a87a18"));
        star.setStrokeWidth(Math.max(0.4, r / 28));
        return new Group(rim, face, star);
    }

    private static Shape outline(Polygon p, Color base) {
        p.setFill(base);
        p.setStroke(Color.web("#6c7f96"));
        p.setStrokeWidth(Math.max(0.6, p.getBoundsInLocal().getWidth() / 40));
        return p;
    }

    private static Polygon glint(double r) {
        Polygon glint = new Polygon(-r * 0.36, -r * 0.16, -r * 0.14, -r * 0.44, -r * 0.03, -r * 0.33);
        glint.setFill(Color.color(1, 1, 1, 0.85));
        return glint;
    }

    static Polygon regular(int sides, double radius, double rotation) {
        Polygon p = new Polygon();
        for (int i = 0; i < sides; i++) {
            double a = rotation + 2 * Math.PI * i / sides;
            p.getPoints().addAll(radius * Math.cos(a), radius * Math.sin(a));
        }
        return p;
    }

    /** A four-pointed twinkle. */
    static Polygon sparkle(double x, double y, double r, Color color) {
        Polygon p = new Polygon(x, y - r, x + r * 0.25, y - r * 0.25, x + r, y, x + r * 0.25, y + r * 0.25,
                x, y + r, x - r * 0.25, y + r * 0.25, x - r, y, x - r * 0.25, y - r * 0.25);
        p.setFill(color);
        return p;
    }
}
