package dev.lapidary.ui;

import dev.lapidary.core.Gem;
import javafx.animation.AnimationTimer;
import javafx.scene.CacheHint;
import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.transform.Scale;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The frame shared by the menu screens: a drifting-gem backdrop and a card that fits any window. */
final class MenuScreen {

    private MenuScreen() {
    }

    /** Puts a menu card on the animated backdrop, scaled down when the window is too small for it. */
    static StackPane wrap(Region card) {
        StackPane root = new StackPane(new GemBackdrop(), new FitPane(card, 24));
        root.getStyleClass().add("menu-root");
        return root;
    }

    /**
     * Shows one region at its preferred size (or its maximum width, when it has one), centred and
     * scaled down uniformly when it does not fit. Never scales up.
     */
    static final class FitPane extends Region {
        private final Region content;
        private final double margin;
        private final Scale scale = new Scale(1, 1, 0, 0);

        FitPane(Region content, double margin) {
            this.content = content;
            this.margin = margin;
            content.getTransforms().add(scale);
            getChildren().add(content);
        }

        @Override
        protected void layoutChildren() {
            double max = content.getMaxWidth();
            double width = max > 0 && max < Double.MAX_VALUE ? max : content.prefWidth(-1);
            width = Math.max(width, content.minWidth(-1));
            double height = content.prefHeight(width);
            double s = Math.min(1, Math.min((getWidth() - 2 * margin) / width, (getHeight() - 2 * margin) / height));
            s = Math.max(0.3, s);
            scale.setX(s);
            scale.setY(s);
            content.resize(width, height);
            content.relocate((getWidth() - width * s) / 2, (getHeight() - height * s) / 2);
        }

        @Override
        protected double computePrefWidth(double height) {
            return content.prefWidth(-1) + 2 * margin;
        }

        @Override
        protected double computePrefHeight(double width) {
            return content.prefHeight(-1) + 2 * margin;
        }

        @Override
        protected double computeMinWidth(double height) {
            return 0;
        }

        @Override
        protected double computeMinHeight(double width) {
            return 0;
        }
    }

    /** Gems drifting slowly upwards; animates only while it is shown. */
    static final class GemBackdrop extends Pane {
        private static final int COUNT = 28;

        private final List<Drifter> drifters = new ArrayList<>();
        private final Random random = new Random();
        private final AnimationTimer timer = new AnimationTimer() {
            private long last;

            @Override
            public void handle(long now) {
                double dt = last == 0 ? 0 : Math.min(0.05, (now - last) / 1e9);
                last = now;
                step(dt, now / 1e9);
            }

            @Override
            public void stop() {
                super.stop();
                last = 0;
            }
        };

        GemBackdrop() {
            setMouseTransparent(true);
            setManaged(true);
            for (int i = 0; i < COUNT; i++) {
                Gem gem = Gem.values()[i % Gem.values().length];
                double depth = 0.35 + random.nextDouble() * 0.65;
                Node node = Theme.gem(gem, 18 + depth * 34);
                node.setOpacity(0.12 + depth * 0.33);
                node.setCache(true);
                node.setCacheHint(CacheHint.SPEED);
                Drifter d = new Drifter(node, depth, random.nextDouble(), random.nextDouble(),
                        random.nextDouble() * Math.PI * 2, (random.nextBoolean() ? 1 : -1) * (8 + random.nextDouble() * 22));
                drifters.add(d);
                getChildren().add(node);
            }
            sceneProperty().addListener((obs, old, scene) -> {
                if (scene == null) {
                    timer.stop();
                } else {
                    timer.start();
                }
            });
        }

        private void step(double dt, double seconds) {
            double w = getWidth();
            double h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            for (Drifter d : drifters) {
                d.y -= dt * 0.018 * d.depth;
                if (d.y < -0.08) {
                    d.y = 1.08;
                    d.x = random.nextDouble();
                }
                double sway = Math.sin(seconds * 0.4 + d.phase) * 18 * d.depth;
                d.node.relocate(d.x * w + sway, d.y * h);
                d.node.setRotate(seconds * d.spin);
            }
        }

        private static final class Drifter {
            final Node node;
            final double depth;
            final double phase;
            final double spin;
            double x;
            double y;

            Drifter(Node node, double depth, double x, double y, double phase, double spin) {
                this.node = node;
                this.depth = depth;
                this.x = x;
                this.y = y;
                this.phase = phase;
                this.spin = spin;
            }
        }
    }
}
