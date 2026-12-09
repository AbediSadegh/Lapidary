package dev.lapidary.ui;

import dev.lapidary.core.Gem;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.PathTransition;
import javafx.animation.PauseTransition;
import javafx.animation.RotateTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.QuadCurveTo;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Decorative motion drawn on a transparent layer above the table: pieces flying between places,
 * short announcements and celebration confetti. Nothing here takes part in layout, so effects can
 * never push the table around.
 */
final class Effects {

    static final Duration FLIGHT = Duration.millis(620);

    private final Pane layer;
    private final Label toast = new Label();
    private final List<Animation> running = new ArrayList<>();
    private final Random random = new Random();
    private Animation toastAnimation;
    private double speed = 1;

    /** @param layer a mouse-transparent pane covering the whole view */
    Effects(Pane layer) {
        this.layer = layer;
        toast.getStyleClass().add("toast");
        toast.setOpacity(0);
        toast.setManaged(false);
        layer.getChildren().add(toast);
    }

    /**
     * Sets how long flights take relative to normal: 0.5 is twice as fast; 0 turns flights and
     * confetti off, so pieces simply appear where they land.
     */
    void setSpeed(double durationScale) {
        speed = Math.max(0, durationScale);
    }

    /** Scales a delay or duration by the speed setting. */
    Duration scaled(Duration duration) {
        return duration.multiply(speed);
    }

    /** The box a node occupies, in the effect layer's coordinates, ignoring its effects. */
    Bounds boundsOf(Node node) {
        return layer.sceneToLocal(node.localToScene(node.getLayoutBounds()));
    }

    /**
     * Flies {@code ghost} from one place to another along an arc, scaling it from the size of
     * {@code from} to the size of {@code to}, then removes it and runs {@code arrived}.
     */
    void fly(Region ghost, Bounds from, Bounds to, Duration delay, Runnable arrived) {
        if (speed == 0) {
            if (arrived != null) {
                arrived.run();
            }
            return;
        }
        Duration flightTime = FLIGHT.multiply(speed);
        ghost.setManaged(false);
        ghost.setMouseTransparent(true);
        ghost.setOpacity(0);
        layer.getChildren().add(ghost);
        ghost.applyCss();
        double w = ghost.prefWidth(-1);
        double h = ghost.prefHeight(w);
        ghost.resizeRelocate(0, 0, w, h);
        double startScale = Math.min(from.getWidth() / w, from.getHeight() / h);
        double endScale = Math.max(0.08, Math.min(to.getWidth() / w, to.getHeight() / h));
        ghost.setScaleX(startScale);
        ghost.setScaleY(startScale);

        Point2D start = new Point2D(from.getCenterX(), from.getCenterY());
        Point2D end = new Point2D(to.getCenterX(), to.getCenterY());
        double lift = Math.min(140, start.distance(end) * 0.28);
        Point2D control = start.midpoint(end).add(0, -lift);
        Path path = new Path(new MoveTo(start.getX(), start.getY()),
                new QuadCurveTo(control.getX(), control.getY(), end.getX(), end.getY()));
        PathTransition move = new PathTransition(flightTime, path, ghost);
        move.setInterpolator(Interpolator.EASE_BOTH);

        ScaleTransition resize = new ScaleTransition(flightTime, ghost);
        resize.setFromX(startScale);
        resize.setFromY(startScale);
        resize.setToX(endScale);
        resize.setToY(endScale);
        resize.setInterpolator(Interpolator.EASE_IN);

        FadeTransition appear = new FadeTransition(Duration.millis(90).multiply(speed), ghost);
        appear.setToValue(1);
        FadeTransition vanish = new FadeTransition(Duration.millis(140).multiply(speed), ghost);
        vanish.setDelay(flightTime.subtract(Duration.millis(140).multiply(speed)));
        vanish.setToValue(0);

        ParallelTransition flight = new ParallelTransition(move, resize, appear, vanish);
        flight.setDelay(delay.multiply(speed));
        flight.setOnFinished(e -> {
            layer.getChildren().remove(ghost);
            running.remove(flight);
            if (arrived != null) {
                arrived.run();
            }
        });
        running.add(flight);
        flight.play();
    }

    /** A label that rises and fades above a point, such as "+3" over a score. */
    void floatText(String text, double x, double y, Color color) {
        Label label = new Label(text);
        label.getStyleClass().add("float-text");
        label.setTextFill(color);
        label.setManaged(false);
        label.setMouseTransparent(true);
        layer.getChildren().add(label);
        label.applyCss();
        label.autosize();
        label.relocate(x - label.getWidth() / 2, y - label.getHeight() / 2);
        TranslateTransition rise = new TranslateTransition(Duration.millis(1100), label);
        rise.setByY(-46);
        rise.setInterpolator(Interpolator.EASE_OUT);
        FadeTransition fade = new FadeTransition(Duration.millis(500), label);
        fade.setDelay(Duration.millis(600));
        fade.setToValue(0);
        ParallelTransition all = new ParallelTransition(rise, fade);
        all.setOnFinished(e -> {
            layer.getChildren().remove(label);
            running.remove(all);
        });
        running.add(all);
        all.play();
    }

    /** A short banner at the top of the view. */
    void toast(String text, Color accent) {
        if (toastAnimation != null) {
            toastAnimation.stop();
        }
        toast.setText(text);
        toast.setStyle("-fx-border-color: " + Theme.hex(accent) + ";");
        toast.applyCss();
        toast.autosize();
        toast.relocate((layer.getWidth() - toast.getWidth()) / 2, 62);
        FadeTransition in = new FadeTransition(Duration.millis(180), toast);
        in.setToValue(1);
        TranslateTransition drop = new TranslateTransition(Duration.millis(180), toast);
        drop.setFromY(-10);
        drop.setToY(0);
        FadeTransition out = new FadeTransition(Duration.millis(450), toast);
        out.setToValue(0);
        toastAnimation = new SequentialTransition(new ParallelTransition(in, drop), new PauseTransition(Duration.millis(2300)), out);
        toastAnimation.play();
    }

    /** Gems raining down over the whole view. */
    void confetti() {
        if (speed == 0) {
            return;
        }
        double width = layer.getWidth();
        double height = layer.getHeight();
        for (int i = 0; i < 90; i++) {
            Gem gem = Gem.values()[random.nextInt(Gem.values().length)];
            Node piece = Theme.gem(gem, 12 + random.nextDouble() * 14);
            piece.setManaged(false);
            piece.relocate(random.nextDouble() * width, -40);
            layer.getChildren().add(piece);
            Duration duration = Duration.seconds(2.6 + random.nextDouble() * 2.6);
            TranslateTransition fall = new TranslateTransition(duration, piece);
            fall.setToY(height + 80);
            fall.setToX((random.nextDouble() - 0.5) * 160);
            fall.setInterpolator(Interpolator.EASE_IN);
            RotateTransition spin = new RotateTransition(duration, piece);
            spin.setByAngle((random.nextBoolean() ? 1 : -1) * (180 + random.nextDouble() * 540));
            ParallelTransition drop = new ParallelTransition(fall, spin);
            drop.setDelay(Duration.seconds(random.nextDouble() * 1.8));
            drop.setOnFinished(e -> {
                layer.getChildren().remove(piece);
                running.remove(drop);
            });
            running.add(drop);
            drop.play();
        }
    }

    /** Briefly enlarges a node, to draw the eye to a change. */
    static void pulse(Node node, double scale) {
        ScaleTransition grow = new ScaleTransition(Duration.millis(170), node);
        grow.setFromX(1);
        grow.setFromY(1);
        grow.setToX(scale);
        grow.setToY(scale);
        grow.setAutoReverse(true);
        grow.setCycleCount(2);
        grow.play();
    }

    /** Stops everything and clears the layer. */
    void stop() {
        new ArrayList<>(running).forEach(Animation::stop);
        running.clear();
        if (toastAnimation != null) {
            toastAnimation.stop();
        }
        layer.getChildren().retainAll(toast);
    }
}
