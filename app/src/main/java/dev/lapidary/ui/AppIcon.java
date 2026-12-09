package dev.lapidary.ui;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.StrokeLineJoin;

import java.util.ArrayList;
import java.util.List;

/**
 * The game's icon: a cut ruby on a walnut tile with a gold rim. It is drawn in code at any size,
 * so it stays sharp from a 16-pixel title bar to a 1024-pixel dock tile; {@link IconExport} writes
 * it out for the installers.
 */
final class AppIcon {

    /** Sizes offered to the window system, which picks the best for each place it shows an icon. */
    static final int[] WINDOW_SIZES = {16, 24, 32, 48, 64, 128, 256};

    /** Facet corners in a unit square: girdle (y .38), table (y .12) and the point (y .95). */
    private static final double[][][] FACETS = {
            {{.05, .38}, {.30, .12}, {.27, .38}},
            {{.30, .12}, {.50, .38}, {.27, .38}},
            {{.30, .12}, {.70, .12}, {.50, .38}},
            {{.70, .12}, {.73, .38}, {.50, .38}},
            {{.70, .12}, {.95, .38}, {.73, .38}},
            {{.05, .38}, {.27, .38}, {.50, .95}},
            {{.27, .38}, {.50, .38}, {.50, .95}},
            {{.50, .38}, {.73, .38}, {.50, .95}},
            {{.73, .38}, {.95, .38}, {.50, .95}},
    };
    private static final String[] FACET_COLOURS = {
            "#e8505c", "#ff7f89", "#ffb8bd", "#f45a65", "#b8212f", "#a3121e", "#e0353f", "#8e0f1a", "#6d0b14",
    };

    private AppIcon() {
    }

    /** The icon at every window size; call on the JavaFX thread. */
    static List<Image> images() {
        List<Image> images = new ArrayList<>();
        for (int size : WINDOW_SIZES) {
            images.add(image(size));
        }
        return images;
    }

    /** The icon as an image {@code size} pixels square with a transparent surround. */
    static Image image(int size) {
        SnapshotParameters params = new SnapshotParameters();
        params.setFill(Color.TRANSPARENT);
        return draw(size).snapshot(params, null);
    }

    /** The icon as shapes filling a {@code size} square. */
    static Node draw(double size) {
        double s = size;
        double inset = Math.max(0.5, s * 0.04);
        double arc = s * 0.42;
        Rectangle tile = new Rectangle(inset, inset, s - 2 * inset, s - 2 * inset);
        tile.setArcWidth(arc);
        tile.setArcHeight(arc);
        tile.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#4b3020")), new Stop(1, Color.web("#1a100b"))));
        tile.setStroke(new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#ffe7a6")), new Stop(0.5, Color.web("#c98f2e")), new Stop(1, Color.web("#7a5418"))));
        tile.setStrokeWidth(Math.max(1, s * 0.045));

        Circle glow = new Circle(s / 2, s * 0.47, s * 0.4);
        glow.setFill(new RadialGradient(0, 0, 0.5, 0.5, 0.5, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.color(1, 0.82, 0.45, 0.45)), new Stop(1, Color.color(1, 0.82, 0.45, 0))));

        double gem = s * 0.66;
        double left = (s - gem) / 2;
        double top = s * 0.17;
        Ellipse shadow = new Ellipse(s / 2, top + gem * 0.97, gem * 0.3, gem * 0.05);
        shadow.setFill(Color.color(0, 0, 0, 0.35));

        Group gemShape = new Group();
        for (int i = 0; i < FACETS.length; i++) {
            Polygon facet = new Polygon();
            for (double[] corner : FACETS[i]) {
                facet.getPoints().addAll(left + corner[0] * gem, top + corner[1] * gem);
            }
            facet.setFill(Color.web(FACET_COLOURS[i]));
            facet.setStroke(Color.web("#4a0710"));
            facet.setStrokeWidth(Math.max(0.4, s * 0.012));
            facet.setStrokeLineJoin(StrokeLineJoin.ROUND);
            gemShape.getChildren().add(facet);
        }

        Group root = new Group(tile, glow, shadow, gemShape);
        if (size >= 32) {
            root.getChildren().add(sparkle(left + gem * 0.36, top + gem * 0.2, s * 0.09));
            root.getChildren().add(sparkle(left + gem * 0.86, top + gem * 0.02, s * 0.05));
        }
        // A transparent frame fixes the snapshot to exactly size × size.
        Rectangle frame = new Rectangle(0, 0, s, s);
        frame.setFill(Color.TRANSPARENT);
        root.getChildren().addFirst(frame);
        return root;
    }

    /** A four-pointed glint. */
    private static Node sparkle(double x, double y, double r) {
        double w = r * 0.22;
        Polygon star = new Polygon(x, y - r, x + w, y - w, x + r, y, x + w, y + w, x, y + r, x - w, y + w, x - r, y,
                x - w, y - w);
        star.setFill(Color.web("#fffaf0"));
        return star;
    }
}
