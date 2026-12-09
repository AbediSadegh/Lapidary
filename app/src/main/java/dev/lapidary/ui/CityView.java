package dev.lapidary.ui;

import dev.lapidary.core.City;
import dev.lapidary.core.Gem;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import java.util.List;
import java.util.Random;

/**
 * A city tile (Cities module): the prestige and the card bonuses a player needs to claim it, a
 * skyline, and a marker for each player who currently fulfils it. Fixed size, absolute layout.
 */
final class CityView extends Pane {

    static final double HEIGHT = PatronView.SIZE;

    private final City city;
    private final HBox claimants = new HBox(3);
    private List<Integer> shownClaimants = List.of();

    CityView(City city, double width) {
        this.city = city;
        getStyleClass().add("city");
        setMinSize(width, HEIGHT);
        setPrefSize(width, HEIGHT);
        setMaxSize(width, HEIGHT);

        Rectangle tile = new Rectangle(width, HEIGHT);
        tile.setArcWidth(14);
        tile.setArcHeight(14);
        tile.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#f4dfb4")), new Stop(1, Color.web("#c99a5b"))));
        tile.setStroke(Color.web("#7a5226"));
        tile.setStrokeWidth(2.5);
        getChildren().add(tile);
        getChildren().add(skyline(city.id(), width));

        Node seal = prestigeSeal(city.points());
        seal.relocate(8, 8);
        getChildren().add(seal);

        HBox needs = new HBox(4);
        needs.setAlignment(Pos.CENTER_LEFT);
        for (Gem gem : Gem.COLORS) {
            int n = city.requirement().get(gem);
            if (n > 0) {
                needs.getChildren().add(cardChip(Theme.color(gem), Theme.ink(gem), Integer.toString(n), gem == Gem.BLACK));
            }
        }
        if (city.sameColor() > 0) {
            Node any = cardChip(Color.web("#e8e2f0"), Color.web("#2a2530"), city.sameColor() + "=", false);
            Tooltip.install(any, new Tooltip(city.sameColor() + " cards of any one colour not named on the tile"));
            needs.getChildren().add(any);
        }
        needs.relocate(62, 12);
        getChildren().add(needs);

        Label name = new Label(city.name());
        name.getStyleClass().add("city-name");
        name.setTextOverrun(OverrunStyle.ELLIPSIS);
        name.setMaxWidth(width - 70);
        name.relocate(62, 44);
        getChildren().add(name);

        claimants.setAlignment(Pos.CENTER_RIGHT);
        claimants.relocate(width - 66, HEIGHT - 22);
        claimants.setMinWidth(58);
        claimants.setMaxWidth(58);
        getChildren().add(claimants);

        StringBuilder text = new StringBuilder(city.name()).append("\nClaim it with ").append(city.points())
                .append(" prestige");
        if (!city.requirement().isEmpty()) {
            text.append(" and cards giving ").append(city.requirement().describe());
        }
        if (city.sameColor() > 0) {
            text.append(city.requirement().isEmpty() ? " and " : ", plus ").append(city.sameColor())
                    .append(" cards of one other colour");
        }
        text.append(".\nThe first city claimed ends the game at the end of that round.");
        Tooltip.install(this, new Tooltip(text.toString()));
    }

    City city() {
        return city;
    }

    /** Marks the seats that fulfil this city now. */
    void setClaimants(List<Integer> seats) {
        if (seats.equals(shownClaimants)) {
            return;
        }
        boolean added = seats.size() > shownClaimants.size();
        shownClaimants = List.copyOf(seats);
        claimants.getChildren().clear();
        for (int seat : seats) {
            Circle dot = new Circle(7, Theme.seatColor(seat));
            dot.setStroke(Color.web("#3b2611"));
            dot.setStrokeWidth(1.5);
            claimants.getChildren().add(dot);
        }
        if (added) {
            Effects.pulse(this, 1.06);
        }
    }

    private static Node prestigeSeal(int points) {
        Circle laurel = new Circle(24, 24, 23);
        laurel.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#ffe79a")), new Stop(1, Color.web("#a8771f"))));
        laurel.setStroke(Color.web("#6b4a12"));
        Circle inner = new Circle(24, 24, 18, Color.web("#7b1d16"));
        Label number = new Label(Integer.toString(points));
        number.setFont(Font.font("Georgia", FontWeight.BOLD, 20));
        number.setTextFill(Color.web("#fff3dc"));
        number.setAlignment(Pos.CENTER);
        number.setMinSize(48, 48);
        number.setMaxSize(48, 48);
        Pane seal = new Pane(laurel, inner, number);
        seal.setMinSize(48, 48);
        seal.setMaxSize(48, 48);
        return seal;
    }

    private static Node cardChip(Color fill, Color ink, String text, boolean dark) {
        Rectangle box = new Rectangle(22, 28, fill);
        box.setArcWidth(6);
        box.setArcHeight(6);
        box.setStroke(dark ? Color.web("#9a92a3") : Color.color(0, 0, 0, 0.55));
        Label label = new Label(text);
        label.setFont(Font.font("System", FontWeight.BOLD, 13));
        label.setTextFill(ink);
        StackPane chip = new StackPane(box, label);
        chip.setMinSize(22, 28);
        chip.setMaxSize(22, 28);
        return chip;
    }

    /** Domes, towers and roofs along the bottom edge, different for every face. */
    private static Node skyline(int id, double width) {
        Random rnd = new Random(id * 31L + 5);
        Color ink = Color.color(0.36, 0.2, 0.08, 0.42);
        Pane pane = new Pane();
        double base = HEIGHT - 4;
        double x = 54;
        while (x < width - 10) {
            double w = 12 + rnd.nextDouble() * 16;
            double h = 14 + rnd.nextDouble() * 22;
            Rectangle body = new Rectangle(x, base - h, w, h);
            body.setFill(ink);
            pane.getChildren().add(body);
            switch (rnd.nextInt(3)) {
                case 0 -> {
                    Arc dome = new Arc(x + w / 2, base - h, w / 2, w / 2.2, 0, 180);
                    dome.setType(ArcType.ROUND);
                    dome.setFill(ink);
                    pane.getChildren().add(dome);
                }
                case 1 -> {
                    Polygon roof = new Polygon(x - 1, base - h, x + w + 1, base - h, x + w / 2, base - h - w * 0.8);
                    roof.setFill(ink);
                    pane.getChildren().add(roof);
                }
                default -> {
                    Rectangle spire = new Rectangle(x + w / 2 - 1.5, base - h - 10, 3, 10);
                    spire.setFill(ink);
                    pane.getChildren().add(spire);
                }
            }
            x += w + 2 + rnd.nextDouble() * 6;
        }
        pane.setMouseTransparent(true);
        Rectangle clip = new Rectangle(width, HEIGHT);
        clip.setArcWidth(14);
        clip.setArcHeight(14);
        pane.setClip(clip);
        return pane;
    }
}
