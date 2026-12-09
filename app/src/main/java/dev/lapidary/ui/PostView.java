package dev.lapidary.ui;

import dev.lapidary.core.Gem;
import dev.lapidary.core.TradingPost;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import java.util.List;

/**
 * A trading post (Trading Posts module): the card bonuses that open it, its power, and a coat of
 * arms for every player who has opened it.
 */
final class PostView extends Pane {

    static final double HEIGHT = 74;

    private final TradingPost post;
    private final HBox owners = new HBox(3);
    private List<Integer> shownOwners = List.of();

    PostView(TradingPost post, double width) {
        this.post = post;
        getStyleClass().add("post");
        setMinSize(width, HEIGHT);
        setPrefSize(width, HEIGHT);
        setMaxSize(width, HEIGHT);

        Rectangle tile = new Rectangle(width, HEIGHT);
        tile.setArcWidth(12);
        tile.setArcHeight(12);
        tile.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#3b4f5c")), new Stop(1, Color.web("#1f2a31"))));
        tile.setStroke(Color.web("#a9c2cf"));
        tile.setStrokeWidth(1.5);
        getChildren().add(tile);

        Label name = new Label(post.displayName());
        name.getStyleClass().add("post-name");
        name.relocate(8, 4);
        getChildren().add(name);

        HBox needs = new HBox(3);
        for (Gem gem : Gem.COLORS) {
            int n = post.requirement().get(gem);
            if (n > 0) {
                needs.getChildren().add(chip(gem, n));
            }
        }
        needs.relocate(8, 24);
        getChildren().add(needs);

        Label power = new Label(shortPower(post));
        power.getStyleClass().add("post-power");
        power.setWrapText(true);
        power.setMaxWidth(width - 14);
        power.setMaxHeight(26);
        power.relocate(8, 46);
        getChildren().add(power);

        owners.setAlignment(Pos.CENTER_RIGHT);
        owners.setMinWidth(width * 0.5);
        owners.setMaxWidth(width * 0.5);
        owners.relocate(width * 0.5 - 8, 26);
        getChildren().add(owners);

        Tooltip.install(this, new Tooltip(post.displayName() + "\nOpened by owning cards that give "
                + post.requirement().describe() + ".\n" + post.power()
                + "\nEach player opens at most one trading post per turn."));
    }

    /** The power in a few words, for the tile; the tooltip has the full text. */
    static String shortPower(TradingPost post) {
        return switch (post) {
            case COUNTING_HOUSE -> "+1 gem after every purchase";
            case SCOUTS -> "Reserve blind: draw 2, keep 1";
            case MARKET -> "2 alike? +1 of another colour";
            case MINT -> "Each gold pays for 2 of a colour";
            case EMBASSY -> "+1 prestige per trading post";
        };
    }

    TradingPost post() {
        return post;
    }

    /** Marks the seats that have opened this post. */
    void setOwners(List<Integer> seats) {
        if (seats.equals(shownOwners)) {
            return;
        }
        boolean added = seats.size() > shownOwners.size();
        shownOwners = List.copyOf(seats);
        owners.getChildren().clear();
        for (int seat : seats) {
            owners.getChildren().add(PostView.flag(Theme.seatColor(seat), 14));
        }
        if (added) {
            Effects.pulse(this, 1.08);
        }
    }

    /** A pennant in a player's colour: the mark of an opened trading post. */
    static Node flag(Color color, double size) {
        Circle disc = new Circle(size / 2, size / 2, size / 2 - 0.5, color);
        disc.setStroke(Color.color(0, 0, 0, 0.6));
        Pane icon = new Pane(disc);
        icon.setMinSize(size, size);
        icon.setMaxSize(size, size);
        return icon;
    }

    private static Node chip(Gem gem, int n) {
        Rectangle box = new Rectangle(16, 20, Theme.color(gem));
        box.setArcWidth(5);
        box.setArcHeight(5);
        box.setStroke(gem == Gem.BLACK ? Color.web("#9a92a3") : Color.color(0, 0, 0, 0.55));
        Label label = new Label(Integer.toString(n));
        label.setFont(Font.font("System", FontWeight.BOLD, 11));
        label.setTextFill(Theme.ink(gem));
        StackPane chip = new StackPane(box, label);
        chip.setMinSize(16, 20);
        chip.setMaxSize(16, 20);
        return chip;
    }
}
