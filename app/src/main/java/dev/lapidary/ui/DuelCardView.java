package dev.lapidary.ui;

import dev.lapidary.duel.Ability;
import dev.lapidary.duel.Counterfeiter;
import dev.lapidary.duel.DuelCard;
import dev.lapidary.duel.DuelDescriber;
import dev.lapidary.duel.Royal;
import dev.lapidary.duel.Token;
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
import javafx.scene.paint.Paint;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/**
 * A fixed-size duel card: a jewel card, a counterfeiter, a royal, or the back of a deck. Its
 * {@link #key()} identifies what it shows, so a slot can keep an unchanged card's node.
 */
final class DuelCardView extends Pane {

    static final double WIDTH = 100;
    static final double HEIGHT = 138;
    static final double ROYAL_WIDTH = 92;
    static final double ROYAL_HEIGHT = 112;
    private static final double BORDER = 4;

    private final String key;
    private Label remaining;

    private DuelCardView(String key, double width, double height) {
        this.key = key;
        getStyleClass().add("card");
        setMinSize(width, height);
        setPrefSize(width, height);
        setMaxSize(width, height);
    }

    String key() {
        return key;
    }

    // ---------------------------------------------------------------- jewel cards

    static DuelCardView of(DuelCard card) {
        DuelCardView view = new DuelCardView("card" + card.id(), WIDTH, HEIGHT);
        view.getChildren().add(frame(WIDTH, HEIGHT, Theme.tierMetal(card.level())));
        Rectangle face = inner(WIDTH, HEIGHT, background(card));
        view.getChildren().add(face);

        // A faint jewel in the middle of the card.
        Node motif = card.color() != null ? Theme.gem(card.color().gem(), 58)
                : card.isJoker() ? CardView.prism(56) : DuelPieces.crown(54);
        motif.setOpacity(0.22);
        motif.relocate(WIDTH / 2 - 29, 38);
        view.getChildren().add(motif);

        if (card.points() > 0) {
            Label points = new Label(Integer.toString(card.points()));
            points.setFont(Font.font("Georgia", FontWeight.BOLD, 26));
            points.setTextFill(Color.WHITE);
            points.setStyle("-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.85), 3, 0.6, 0, 1);");
            points.relocate(9, 4);
            view.getChildren().add(points);
        }
        if (card.crowns() > 0) {
            HBox crowns = new HBox(1);
            for (int i = 0; i < card.crowns(); i++) {
                crowns.getChildren().add(DuelPieces.crown(15));
            }
            crowns.relocate(WIDTH / 2 - card.crowns() * 8 + (card.points() > 0 ? 6 : -8), 10);
            view.getChildren().add(crowns);
        }
        Node bonus = bonus(card);
        bonus.relocate(WIDTH - BORDER - 34, BORDER + 3);
        view.getChildren().add(bonus);

        if (card.ability() != Ability.NONE && card.ability() != Ability.JOKER) {
            Node badge = abilityBadge(card);
            badge.relocate(BORDER + 4, 74);
            view.getChildren().add(badge);
        }

        Label name = new Label(card.name());
        name.getStyleClass().add("card-name");
        name.setTextFill(Color.web("#fff6e6"));
        name.setTextOverrun(OverrunStyle.ELLIPSIS);
        name.setAlignment(Pos.CENTER);
        name.setMinWidth(WIDTH - 2 * BORDER);
        name.setMaxWidth(WIDTH - 2 * BORDER);
        name.relocate(BORDER, 98);
        name.setStyle("-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.9), 2, 0.6, 0, 0);");
        view.getChildren().add(name);

        HBox cost = DuelPieces.chips(card.cost(), 16);
        cost.setMinWidth(WIDTH - 2 * BORDER);
        cost.setMaxWidth(WIDTH - 2 * BORDER);
        cost.relocate(BORDER, HEIGHT - BORDER - 21);
        Rectangle plaque = new Rectangle(BORDER, HEIGHT - BORDER - 24, WIDTH - 2 * BORDER, 24);
        plaque.setFill(Color.color(0.05, 0.03, 0.02, 0.55));
        view.getChildren().addAll(plaque, cost);

        Tooltip.install(view, new Tooltip(describe(card)));
        return view;
    }

    static String describe(DuelCard card) {
        StringBuilder text = new StringBuilder(card.name()).append("  ·  level ")
                .append(DuelDescriber.roman(card.level())).append('\n');
        if (card.isJoker()) {
            text.append("Bonus: 1 of a colour you already have\n");
        } else if (card.bonus() > 0) {
            text.append("Bonus: ").append(card.bonus()).append(' ').append(card.color().displayName()).append('\n');
        } else {
            text.append("No bonus\n");
        }
        if (card.points() > 0) {
            text.append("Prestige: ").append(card.points()).append('\n');
        }
        if (card.crowns() > 0) {
            text.append("Crowns: ").append(card.crowns()).append('\n');
        }
        if (card.ability() != Ability.NONE) {
            text.append(card.ability().text()).append('\n');
        }
        return text.append("Cost: ").append(card.cost().describe()).toString();
    }

    private static Paint background(DuelCard card) {
        if (card.color() != null) {
            return Theme.cardBackground(card.color().gem());
        }
        return card.isJoker() ? Theme.cardBackground(Color.web("#b9a6e0")) : Theme.cardBackground(Color.web("#8d8378"));
    }

    private static Node bonus(DuelCard card) {
        if (card.isJoker()) {
            return CardView.prism(30);
        }
        if (card.bonus() == 0) {
            return new Pane();
        }
        if (card.bonus() == 1) {
            return Theme.gem(card.color().gem(), 30);
        }
        Node back = Theme.gem(card.color().gem(), 24);
        Node front = Theme.gem(card.color().gem(), 24);
        back.relocate(0, 0);
        front.relocate(8, 9);
        Pane pair = new Pane(back, front);
        pair.setMinSize(34, 34);
        pair.setMaxSize(34, 34);
        return pair;
    }

    private static Node abilityBadge(DuelCard card) {
        Circle disc = new Circle(12, Color.color(0.06, 0.04, 0.03, 0.85));
        disc.setStroke(Color.web("#ffd36b"));
        disc.setStrokeWidth(1.5);
        Node symbol = switch (card.ability()) {
            case EXTRA_TURN -> glyph("↻");
            case STEAL -> glyph("✋");
            case PRIVILEGE -> DuelPieces.privilege(18);
            case TAKE_TOKEN -> DuelPieces.token(card.color(), 15);
            default -> glyph("");
        };
        StackPane badge = new StackPane(disc, symbol);
        badge.setMinSize(24, 24);
        badge.setMaxSize(24, 24);
        return badge;
    }

    private static Label glyph(String text) {
        Label label = new Label(text);
        label.setFont(Font.font("System", FontWeight.BOLD, 14));
        label.setTextFill(Color.web("#ffe7a6"));
        return label;
    }

    // ---------------------------------------------------------------- counterfeiters

    static DuelCardView of(Counterfeiter cf) {
        DuelCardView view = new DuelCardView("cf" + cf.id(), WIDTH, HEIGHT);
        view.getChildren().add(frame(WIDTH, HEIGHT, new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#bff3ec")), new Stop(0.5, Color.web("#2d8f84")), new Stop(1, Color.web("#bff3ec")))));
        view.getChildren().add(inner(WIDTH, HEIGHT, new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#3b2d52")), new Stop(1, Color.web("#140f1d")))));
        Node glass = DuelPieces.token(Token.GLASS, 28);
        glass.relocate(BORDER + 4, BORDER + 4);
        view.getChildren().add(glass);
        if (cf.color() != null) {
            Node gem = Theme.gem(cf.color().gem(), 28);
            gem.relocate(WIDTH - BORDER - 32, BORDER + 4);
            view.getChildren().add(gem);
        } else if (cf.power() == Counterfeiter.Power.CROWNS) {
            HBox crowns = new HBox(1, DuelPieces.crown(15), DuelPieces.crown(15));
            crowns.relocate(WIDTH - BORDER - 36, BORDER + 9);
            view.getChildren().add(crowns);
        }
        Label name = new Label(cf.name());
        name.getStyleClass().add("card-name");
        name.setTextFill(Color.web("#d9fff9"));
        name.setTextOverrun(OverrunStyle.ELLIPSIS);
        name.setMaxWidth(WIDTH - 2 * BORDER - 6);
        name.relocate(BORDER + 4, 38);
        Label power = new Label(DuelView.shortPower(cf.power()));
        power.getStyleClass().add("cf-power");
        power.setWrapText(true);
        power.setMaxWidth(WIDTH - 2 * BORDER - 8);
        power.setMaxHeight(52);
        power.relocate(BORDER + 4, 54);
        HBox cost = DuelPieces.chips(cf.cost(), 16);
        cost.setMinWidth(WIDTH - 2 * BORDER);
        cost.setMaxWidth(WIDTH - 2 * BORDER);
        cost.relocate(BORDER, HEIGHT - BORDER - 21);
        view.getChildren().addAll(name, power, cost);
        Tooltip.install(view, new Tooltip(cf.name() + "  ·  counterfeiter\n" + cf.power().text()
                + "\nCost: " + cf.cost().describe() + "\nEach counterfeiter's power works once per turn."));
        return view;
    }

    // ---------------------------------------------------------------- royals

    static DuelCardView of(Royal royal) {
        DuelCardView view = new DuelCardView("royal" + royal.id(), ROYAL_WIDTH, ROYAL_HEIGHT);
        view.getStyleClass().add("royal");
        view.getChildren().add(frame(ROYAL_WIDTH, ROYAL_HEIGHT, new LinearGradient(0, 0, 1, 1, true,
                CycleMethod.NO_CYCLE, new Stop(0, Color.web("#ffe79a")), new Stop(0.5, Color.web("#a8771f")),
                new Stop(1, Color.web("#ffe79a")))));
        view.getChildren().add(inner(ROYAL_WIDTH, ROYAL_HEIGHT, new LinearGradient(0, 0, 0, 1, true,
                CycleMethod.NO_CYCLE, new Stop(0, Color.web("#7b1d16")), new Stop(1, Color.web("#3a0c09")))));
        Node crown = DuelPieces.crown(34);
        crown.relocate(ROYAL_WIDTH / 2 - 17, 10);
        Label points = new Label(Integer.toString(royal.points()));
        points.setFont(Font.font("Georgia", FontWeight.BOLD, 22));
        points.setTextFill(Color.web("#ffe7a6"));
        points.relocate(10, 6);
        Label power = new Label(royal.power() == Royal.Power.NONE ? royal.name() : DuelView.shortPower(royal.power()));
        power.getStyleClass().add("royal-power");
        power.setWrapText(true);
        power.setAlignment(Pos.CENTER);
        power.setMinWidth(ROYAL_WIDTH - 14);
        power.setMaxWidth(ROYAL_WIDTH - 14);
        power.setMaxHeight(56);
        power.relocate(7, 50);
        view.getChildren().addAll(crown, points, power);
        Tooltip.install(view, new Tooltip(royal.name() + "  ·  royal\nPrestige: " + royal.points()
                + (royal.power() == Royal.Power.NONE ? "" : "\n" + royal.power().text())));
        return view;
    }

    // ---------------------------------------------------------------- backs

    /** The back of a jewel deck; shows how many remain. */
    static DuelCardView back(int level, int remaining) {
        DuelCardView view = new DuelCardView("back" + level, WIDTH, HEIGHT);
        view.getStyleClass().add("card-back");
        view.getChildren().add(frame(WIDTH, HEIGHT, Theme.tierMetal(level)));
        Color tone = switch (level) {
            case 1 -> Color.web("#2f6b45");
            case 2 -> Color.web("#8a6420");
            default -> Color.web("#2d4f96");
        };
        view.getChildren().add(inner(WIDTH, HEIGHT, new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, tone.brighter()), new Stop(1, tone.darker().darker()))));
        Label numeral = new Label(DuelDescriber.roman(level));
        numeral.getStyleClass().add("card-back-numeral");
        numeral.setAlignment(Pos.CENTER);
        numeral.setMinSize(WIDTH, 50);
        numeral.relocate(0, HEIGHT / 2 - 34);
        view.getChildren().add(numeral);
        view.addRemaining(remaining);
        return view;
    }

    /** The back of the counterfeiters' deck. */
    static DuelCardView marketBack(int remaining) {
        DuelCardView view = new DuelCardView("cfback", WIDTH, HEIGHT);
        view.getStyleClass().add("card-back");
        view.getChildren().add(frame(WIDTH, HEIGHT, Color.web("#2d8f84")));
        view.getChildren().add(inner(WIDTH, HEIGHT, new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#4a3a66")), new Stop(1, Color.web("#140f1d")))));
        Node glass = DuelPieces.token(Token.GLASS, 46);
        glass.relocate(WIDTH / 2 - 23, HEIGHT / 2 - 36);
        Label caption = new Label("Counterfeiters");
        caption.getStyleClass().add("card-back-caption");
        caption.setAlignment(Pos.CENTER);
        caption.setMinWidth(WIDTH);
        caption.relocate(0, HEIGHT / 2 + 14);
        view.getChildren().addAll(glass, caption);
        view.addRemaining(remaining);
        return view;
    }

    /** A reserved card the viewer may not see. */
    static DuelCardView hidden(int level) {
        DuelCardView view = back(level, -1);
        Tooltip.install(view, new Tooltip("A card reserved face down from deck " + DuelDescriber.roman(level)));
        return view;
    }

    private void addRemaining(int count) {
        if (count < 0) {
            return;
        }
        remaining = new Label();
        remaining.getStyleClass().add("card-back-count");
        remaining.setAlignment(Pos.CENTER);
        remaining.setMinWidth(getMinWidth());
        remaining.relocate(0, getMinHeight() - 24);
        getChildren().add(remaining);
        setRemaining(count);
    }

    void setRemaining(int count) {
        if (remaining != null) {
            remaining.setText(count + " left");
        }
    }

    private static Rectangle frame(double w, double h, Paint paint) {
        Rectangle frame = new Rectangle(w, h);
        frame.setArcWidth(14);
        frame.setArcHeight(14);
        frame.setFill(paint);
        frame.setStroke(Color.color(0, 0, 0, 0.55));
        return frame;
    }

    private static Rectangle inner(double w, double h, Paint paint) {
        Rectangle inner = new Rectangle(BORDER, BORDER, w - 2 * BORDER, h - 2 * BORDER);
        inner.setArcWidth(10);
        inner.setArcHeight(10);
        inner.setFill(paint);
        return inner;
    }
}
