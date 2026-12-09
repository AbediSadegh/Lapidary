package dev.lapidary.ui;

import dev.lapidary.core.Card;
import dev.lapidary.core.CardKind;
import dev.lapidary.core.Gem;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.TurnDescriber;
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
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/**
 * A development card, face up or face down. Every card is exactly {@link #WIDTH} by
 * {@link #HEIGHT} and its parts are placed absolutely, so nothing on it can change its size.
 */
final class CardView extends StackPane {

    static final double WIDTH = 112;
    static final double HEIGHT = 156;
    private static final double BORDER = 5;
    private static final double INNER_W = WIDTH - 2 * BORDER;
    private static final double INNER_H = HEIGHT - 2 * BORDER;
    private static final double ART_H = 94;
    private static final double RIBBON_H = 17;

    private final Card card;
    private Label remaining;

    private CardView(Card card) {
        this.card = card;
        getStyleClass().add("card");
        setMinSize(WIDTH, HEIGHT);
        setPrefSize(WIDTH, HEIGHT);
        setMaxSize(WIDTH, HEIGHT);
    }

    /** The card shown, or null for a card back. */
    Card card() {
        return card;
    }

    static CardView faceUp(Card card) {
        CardView view = new CardView(card);
        Pane inner = innerPane();

        Rectangle background = new Rectangle(INNER_W, INNER_H);
        background.setFill(card.bonus() != null ? Theme.cardBackground(card.bonus())
                : Theme.cardBackground(CardArt.tint(card)));
        Pane art = CardArt.scene(card, INNER_W, ART_H);

        Rectangle ribbon = new Rectangle(0, ART_H, INNER_W, RIBBON_H);
        ribbon.setFill(Color.color(0.06, 0.04, 0.03, 0.72));
        Label name = new Label(card.name());
        name.getStyleClass().add("card-name");
        name.setTextFill(Color.web("#fff3dc"));
        name.setTextOverrun(OverrunStyle.ELLIPSIS);
        name.setAlignment(Pos.CENTER);
        name.setMinSize(INNER_W, RIBBON_H);
        name.setMaxSize(INNER_W, RIBBON_H);
        name.relocate(0, ART_H);

        double plaqueY = ART_H + RIBBON_H;
        Rectangle plaque = new Rectangle(0, plaqueY, INNER_W, INNER_H - plaqueY);
        plaque.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#2a211b")), new Stop(1, Color.web("#140f0c"))));
        HBox price = new HBox(3);
        price.setAlignment(Pos.CENTER);
        if (card.kind() == CardKind.SACRIFICE) {
            price.getChildren().add(sacrificePrice(card.sacrificeColor()));
        }
        for (Gem gem : Gem.COLORS) {
            int n = card.cost().get(gem);
            if (n > 0) {
                price.getChildren().add(costChip(gem, n, 10.5));
            }
        }
        price.setMinSize(INNER_W, INNER_H - plaqueY);
        price.setMaxSize(INNER_W, INNER_H - plaqueY);
        price.relocate(0, plaqueY);

        Circle halo = new Circle(19, 19, 17, new RadialGradient(0, 0, 0.5, 0.5, 0.5, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.color(1, 1, 1, 0.75)), new Stop(1, Color.color(1, 1, 1, 0))));
        Node bonus = bonusIcon(card);
        bonus.relocate(4, 4);

        inner.getChildren().addAll(background, art, ribbon, name, plaque, price, halo, bonus);
        if (card.kind().freeTier() > 0) {
            Node badge = takeBadge(card.kind().freeTier());
            badge.relocate(4, ART_H - 20);
            inner.getChildren().add(badge);
        }
        if (card.points() > 0) {
            Node seal = seal(card.points());
            seal.relocate(INNER_W - 33, 3);
            inner.getChildren().add(seal);
        }
        view.getChildren().addAll(frame(card.tier(), card.isOrient()), inner);
        Tooltip.install(view, new Tooltip(tooltip(card)));
        return view;
    }

    private static String tooltip(Card card) {
        StringBuilder text = new StringBuilder(card.name()).append("  ·  ")
                .append(card.isOrient() ? "Orient " : "").append("tier ").append(TurnDescriber.roman(card.tier())).append('\n');
        if (card.kind() == CardKind.STANDARD) {
            text.append("Bonus: one ").append(card.bonus().displayName()).append(" off every purchase\n");
        } else {
            text.append(card.kind().description()).append('\n');
        }
        text.append("Prestige: ").append(card.points()).append('\n');
        if (card.kind() == CardKind.SACRIFICE) {
            text.append("Cost: discard 2 of your ").append(card.sacrificeColor().displayName()).append(" cards");
        } else {
            text.append("Cost: ").append(card.cost().describe());
        }
        return text.toString();
    }

    /** The bonus a card gives, drawn in its top-left corner. */
    private static Node bonusIcon(Card card) {
        return switch (card.kind()) {
            case DOUBLE_GOLD -> {
                Node coin = Theme.gem(Gem.GOLD, 30);
                Label times = new Label("×2");
                times.getStyleClass().add("card-badge-text");
                StackPane icon = new StackPane(coin, times);
                icon.setMinSize(30, 30);
                icon.setMaxSize(30, 30);
                yield icon;
            }
            case JOKER, JOKER_TAKE -> prism(30);
            case DOUBLE_BONUS -> {
                Node back = Theme.gem(card.bonus(), 24);
                Node front = Theme.gem(card.bonus(), 24);
                back.relocate(0, 0);
                front.relocate(10, 8);
                Pane pair = new Pane(back, front);
                pair.setMinSize(34, 32);
                pair.setMaxSize(34, 32);
                yield pair;
            }
            default -> Theme.gem(card.bonus(), 30);
        };
    }

    /** A five-coloured wheel: a card that copies one of its owner's colours. */
    static Node prism(double size) {
        Pane wheel = new Pane();
        double r = size / 2;
        for (int i = 0; i < Gem.COLORS.size(); i++) {
            Arc slice = new Arc(r, r, r - 1, r - 1, 90 + i * 72, 72);
            slice.setType(ArcType.ROUND);
            slice.setFill(Theme.color(Gem.COLORS.get(i)));
            slice.setStroke(Color.color(0, 0, 0, 0.35));
            wheel.getChildren().add(slice);
        }
        Circle hub = new Circle(r, r, r * 0.38, Color.web("#f7f2ff"));
        hub.setStroke(Color.color(0, 0, 0, 0.4));
        wheel.getChildren().add(hub);
        wheel.setMinSize(size, size);
        wheel.setMaxSize(size, size);
        return wheel;
    }

    private static Node takeBadge(int tier) {
        Label text = new Label("+ free " + TurnDescriber.roman(tier));
        text.getStyleClass().add("card-take-badge");
        return text;
    }

    private static Node sacrificePrice(Gem color) {
        Pane cards = new Pane();
        for (int i = 0; i < 2; i++) {
            Rectangle r = new Rectangle(i * 7, i * 2, 14, 19);
            r.setFill(Theme.color(color));
            r.setArcWidth(4);
            r.setArcHeight(4);
            r.setStroke(Color.color(0, 0, 0, 0.6));
            cards.getChildren().add(r);
        }
        cards.setMinSize(22, 22);
        cards.setMaxSize(22, 22);
        Label times = new Label("discard 2");
        times.getStyleClass().add("card-sacrifice-text");
        HBox box = new HBox(4, cards, times);
        box.setAlignment(Pos.CENTER);
        return box;
    }

    /** The back of a card of the given tier; shows how many remain when {@code remaining >= 0}. */
    static CardView faceDown(int tier, int remaining) {
        return faceDown(tier, remaining, false);
    }

    /** The back of a base or Orient card. */
    static CardView faceDown(int tier, int remaining, boolean orient) {
        CardView view = new CardView(null);
        view.getStyleClass().add("card-back");
        Pane inner = innerPane();
        Color tone = orient ? Color.web(switch (tier) {
            case 1 -> "#8c2f26";
            case 2 -> "#7a2048";
            default -> "#5a1f6e";
        }) : switch (tier) {
            case 1 -> Color.web("#2f6b45");
            case 2 -> Color.web("#8a6420");
            default -> Color.web("#2d4f96");
        };
        Rectangle background = new Rectangle(INNER_W, INNER_H);
        background.setFill(new RadialGradient(0, 0, 0.5, 0.45, 0.8, true, CycleMethod.NO_CYCLE,
                new Stop(0, tone.interpolate(Color.WHITE, 0.2)), new Stop(1, tone.interpolate(Color.BLACK, 0.55))));
        inner.getChildren().add(background);
        // Diamond lattice.
        for (double d = -INNER_H; d < INNER_W + INNER_H; d += 14) {
            for (Line l : new Line[] {new Line(d, 0, d + INNER_H, INNER_H), new Line(d, INNER_H, d + INNER_H, 0)}) {
                l.setStroke(Color.color(1, 0.92, 0.7, 0.12));
                l.setStrokeWidth(1);
                inner.getChildren().add(l);
            }
        }
        Circle medallion = new Circle(INNER_W / 2, INNER_H / 2 - 8, 30);
        medallion.setFill(tone.interpolate(Color.BLACK, 0.35));
        medallion.setStroke(Theme.tierMetal(tier));
        medallion.setStrokeWidth(3);
        Label numeral = new Label(TurnDescriber.roman(tier));
        numeral.getStyleClass().add("card-back-numeral");
        numeral.setAlignment(Pos.CENTER);
        numeral.setMinSize(INNER_W, 60);
        numeral.setMaxSize(INNER_W, 60);
        numeral.relocate(0, INNER_H / 2 - 38);
        inner.getChildren().addAll(medallion, numeral);
        if (remaining >= 0) {
            Label count = new Label();
            count.getStyleClass().add("card-back-count");
            count.setAlignment(Pos.CENTER);
            count.setMinSize(INNER_W, 20);
            count.setMaxSize(INNER_W, 20);
            count.relocate(0, INNER_H - 28);
            inner.getChildren().add(count);
            view.remaining = count;
            view.setRemaining(remaining);
        }
        if (orient) {
            Label caption = new Label("ORIENT");
            caption.getStyleClass().add("card-back-caption");
            caption.setAlignment(Pos.CENTER);
            caption.setMinSize(INNER_W, 16);
            caption.setMaxSize(INNER_W, 16);
            caption.relocate(0, 8);
            inner.getChildren().add(caption);
        }
        view.getChildren().addAll(frame(tier, orient), inner);
        return view;
    }

    void setRemaining(int count) {
        if (remaining != null) {
            remaining.setText(count + (count == 1 ? " card" : " cards"));
        }
    }

    /** A row of coloured chips with numbers, used for prices and payments. */
    static HBox priceRow(TokenSet tokens, double radius) {
        HBox row = new HBox(3);
        row.setAlignment(Pos.CENTER);
        for (Gem gem : Gem.values()) {
            if (tokens.get(gem) > 0) {
                row.getChildren().add(costChip(gem, tokens.get(gem), radius));
            }
        }
        return row;
    }

    static Node costChip(Gem gem, int n, double radius) {
        Circle circle = new Circle(radius, Theme.color(gem));
        circle.setStroke(gem == Gem.BLACK ? Color.web("#9a92a3") : Color.color(0, 0, 0, 0.6));
        circle.setStrokeWidth(1.2);
        Label label = new Label(Integer.toString(n));
        label.setFont(Font.font("System", FontWeight.BOLD, radius * 1.15));
        label.setTextFill(Theme.ink(gem));
        StackPane chip = new StackPane(circle, label);
        chip.setMinSize(radius * 2, radius * 2);
        chip.setMaxSize(radius * 2, radius * 2);
        return chip;
    }

    private static Node seal(int points) {
        Circle wax = new Circle(15, 15, 14);
        wax.setFill(new RadialGradient(0, 0, 0.35, 0.3, 0.8, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#e0524a")), new Stop(1, Color.web("#6e1412"))));
        wax.setStroke(Color.web("#4a0c0b"));
        wax.setStrokeWidth(1.5);
        Circle ring = new Circle(15, 15, 10.5, Color.TRANSPARENT);
        ring.setStroke(Color.color(1, 0.85, 0.8, 0.45));
        ring.setStrokeWidth(1);
        Label number = new Label(Integer.toString(points));
        number.setFont(Font.font("Georgia", FontWeight.BOLD, 17));
        number.setTextFill(Color.web("#fff1e6"));
        number.setAlignment(Pos.CENTER);
        number.setMinSize(30, 30);
        number.setMaxSize(30, 30);
        Pane seal = new Pane(wax, ring, number);
        seal.setMinSize(30, 30);
        seal.setMaxSize(30, 30);
        return seal;
    }

    private static Pane innerPane() {
        Pane inner = new Pane();
        inner.setMinSize(INNER_W, INNER_H);
        inner.setPrefSize(INNER_W, INNER_H);
        inner.setMaxSize(INNER_W, INNER_H);
        Rectangle clip = new Rectangle(INNER_W, INNER_H);
        clip.setArcWidth(12);
        clip.setArcHeight(12);
        inner.setClip(clip);
        return inner;
    }

    private static Rectangle frame(int tier, boolean orient) {
        Rectangle frame = new Rectangle(WIDTH, HEIGHT);
        frame.setArcWidth(16);
        frame.setArcHeight(16);
        frame.setFill(orient ? Theme.lacquer(tier) : Theme.tierMetal(tier));
        frame.setStroke(Color.color(0, 0, 0, 0.6));
        frame.setStrokeWidth(1);
        frame.getStyleClass().add("card-frame");
        return frame;
    }
}
