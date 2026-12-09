package dev.lapidary.ui;

import dev.lapidary.duel.Counterfeiter;
import dev.lapidary.duel.DuelPlayer;
import dev.lapidary.duel.DuelRules;
import dev.lapidary.duel.Royal;
import dev.lapidary.duel.Token;
import dev.lapidary.session.Seat;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A duellist: the three ways to win and how close they are, tokens, privileges, bonuses and
 * points per colour, reserved cards, royals and counterfeiters. Fixed size.
 */
final class DuelPlayerPanel extends VBox {

    static final double WIDTH = 370;
    static final double BASE_HEIGHT = 222;
    static final double COUNTERFEITER_ROW = 30;
    static final double MINI_SCALE = 0.44;
    static final double MINI_W = DuelCardView.WIDTH * MINI_SCALE;
    static final double MINI_H = DuelCardView.HEIGHT * MINI_SCALE;

    private final int seat;
    private final boolean counterfeiterModule;
    private final double height;
    private final Label name = new Label();
    private final Label kind = new Label();
    private final HBox privileges = new HBox(3);
    private final Label points = new Label();
    private final Label crowns = new Label();
    private final Label colorPoints = new Label();
    private final StackPane bestGem = new StackPane();
    private final Map<Token, Label> tokenCounts = new EnumMap<>(Token.class);
    private final Map<Token, Node> tokenChips = new EnumMap<>(Token.class);
    private final Label tokenTotal = new Label();
    private final Map<Token, Label> bonusCounts = new EnumMap<>(Token.class);
    private final Map<Token, Label> pointsByColor = new EnumMap<>(Token.class);
    private final Map<Token, Node> bonusNodes = new EnumMap<>(Token.class);
    final List<DuelSlot> reserved = new ArrayList<>();
    private final HBox royals = new HBox(4);
    private final HBox counterfeiters = new HBox(4);
    private int shownPrivileges = -1;
    private List<Royal> shownRoyals;
    private List<Counterfeiter> shownCounterfeiters;
    private Set<Integer> shownUsed;

    DuelPlayerPanel(int seat, boolean counterfeiterModule) {
        super(5);
        this.seat = seat;
        this.counterfeiterModule = counterfeiterModule;
        this.height = BASE_HEIGHT + (counterfeiterModule ? COUNTERFEITER_ROW : 0);
        getStyleClass().add("player-panel");
        setPadding(new Insets(8, 10, 8, 10));
        setMinSize(WIDTH, height);
        setPrefSize(WIDTH, height);
        setMaxSize(WIDTH, height);
        setStyle("-fx-border-color: " + Theme.rgba(Theme.seatColor(seat).deriveColor(0, 1, 1, 0.4)) + ";");

        // Header: avatar, name, privileges.
        Circle avatar = new Circle(12, Theme.seatColor(seat));
        avatar.setStroke(Color.color(0, 0, 0, 0.6));
        name.getStyleClass().add("player-name");
        name.setTextOverrun(OverrunStyle.ELLIPSIS);
        name.setMaxWidth(190);
        kind.getStyleClass().add("player-kind");
        Region grow = new Region();
        HBox.setHgrow(grow, Priority.ALWAYS);
        tokenTotal.getStyleClass().add("player-kind");
        privileges.setAlignment(Pos.CENTER_RIGHT);
        Tooltip.install(privileges, new Tooltip("Privileges: before your main action, return one to take any "
                + "token but gold from the board"));
        HBox header = new HBox(8, avatar, name, kind, grow, tokenTotal, privileges);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setMinHeight(26);
        header.setMaxHeight(26);

        // The three victory tracks.
        points.getStyleClass().add("duel-goal");
        crowns.getStyleClass().add("duel-goal");
        crowns.setGraphic(DuelPieces.crown(15));
        colorPoints.getStyleClass().add("duel-goal");
        bestGem.setMinSize(16, 16);
        colorPoints.setGraphic(bestGem);
        Tooltip.install(points, new Tooltip("Prestige points: " + DuelRules.WIN_POINTS + " wins"));
        Tooltip.install(crowns, new Tooltip("Crowns: " + DuelRules.WIN_CROWNS + " win"));
        Tooltip.install(colorPoints, new Tooltip("Prestige on cards of one colour: " + DuelRules.WIN_COLOR_POINTS + " win"));
        HBox goals = new HBox(14, points, crowns, colorPoints);
        goals.setAlignment(Pos.CENTER_LEFT);
        goals.setMinHeight(22);
        goals.setMaxHeight(22);

        // Tokens.
        HBox tokenRow = new HBox(6);
        tokenRow.setAlignment(Pos.CENTER_LEFT);
        for (Token t : Token.values()) {
            if (t == Token.GLASS && !counterfeiterModule) {
                continue;
            }
            Node chip = DuelPieces.token(t, 22);
            Label count = new Label("0");
            count.getStyleClass().add("duel-count");
            HBox pair = new HBox(2, chip, count);
            pair.setAlignment(Pos.CENTER_LEFT);
            pair.setMinWidth(38);
            Tooltip.install(pair, new Tooltip(t.displayName()));
            tokenChips.put(t, chip);
            tokenCounts.put(t, count);
            tokenRow.getChildren().add(pair);
        }
        tokenRow.setMinHeight(28);
        tokenRow.setMaxHeight(28);

        // Bonuses and points by colour.
        HBox colors = new HBox(6);
        colors.setAlignment(Pos.CENTER_LEFT);
        for (Token t : Token.COLORS) {
            Node gem = Theme.gem(t.gem(), 18);
            Label bonus = new Label("0");
            bonus.getStyleClass().add("duel-bonus");
            Label pts = new Label();
            pts.getStyleClass().add("duel-color-points");
            VBox numbers = new VBox(-2, bonus, pts);
            HBox column = new HBox(3, gem, numbers);
            column.setAlignment(Pos.CENTER_LEFT);
            column.getStyleClass().add("duel-color");
            column.setMinWidth(64);
            Tooltip.install(column, new Tooltip(t.displayName() + ": bonuses, and prestige on these cards"));
            bonusCounts.put(t, bonus);
            pointsByColor.put(t, pts);
            bonusNodes.put(t, column);
            colors.getChildren().add(column);
        }
        colors.setMinHeight(34);
        colors.setMaxHeight(34);

        // Reserved cards and royals.
        HBox hand = new HBox(4);
        hand.setAlignment(Pos.CENTER_LEFT);
        int slots = counterfeiterModule ? DuelRules.LARGE_RESERVED : DuelRules.MAX_RESERVED;
        for (int i = 0; i < slots; i++) {
            DuelSlot slot = new DuelSlot(MINI_W, MINI_H, MINI_SCALE, null);
            slot.getStyleClass().add("mini-card-slot");
            reserved.add(slot);
            hand.getChildren().add(slot);
        }
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        royals.setAlignment(Pos.CENTER_RIGHT);
        Tooltip.install(royals, new Tooltip("Royal cards"));
        HBox bottom = new HBox(6, hand, spacer, royals);
        bottom.setAlignment(Pos.CENTER_LEFT);
        bottom.setMinHeight(MINI_H);
        bottom.setMaxHeight(MINI_H);

        getChildren().addAll(header, goals, tokenRow, colors, bottom);
        if (counterfeiterModule) {
            counterfeiters.setAlignment(Pos.CENTER_LEFT);
            counterfeiters.setMinHeight(COUNTERFEITER_ROW - 6);
            counterfeiters.setMaxHeight(COUNTERFEITER_ROW - 6);
            getChildren().add(counterfeiters);
        }
    }

    double panelHeight() {
        return height;
    }

    /**
     * @param showHidden whether cards reserved face down are shown (to their owner only)
     * @param used       counterfeiters already used this turn
     */
    void update(DuelPlayer player, Seat seatInfo, boolean current, boolean showHidden, Set<Integer> used) {
        name.setText(player.name());
        kind.setText(seatInfo.describeKind());
        if (player.privileges() != shownPrivileges) {
            shownPrivileges = player.privileges();
            privileges.getChildren().clear();
            for (int i = 0; i < player.privileges(); i++) {
                privileges.getChildren().add(DuelPieces.privilege(22));
            }
            if (player.privileges() > 0) {
                Effects.pulse(privileges, 1.25);
            }
        }
        int crownGoal = player.hasRoyal(Royal.Power.NINE_CROWNS) ? DuelRules.REDUCED_WIN : DuelRules.WIN_CROWNS;
        int colorGoal = player.hasRoyal(Royal.Power.NINE_POINTS_COLOR) ? DuelRules.REDUCED_WIN : DuelRules.WIN_COLOR_POINTS;
        setGoal(points, "★ " + player.points() + " / " + DuelRules.WIN_POINTS, player.points(), DuelRules.WIN_POINTS);
        setGoal(crowns, player.crowns() + " / " + crownGoal, player.crowns(), crownGoal);
        Token best = Token.COLORS.stream().max((a, b) -> Integer.compare(player.pointsOf(a), player.pointsOf(b)))
                .orElse(Token.WHITE);
        int bestPoints = player.pointsOf(best);
        bestGem.getChildren().setAll(bestPoints > 0 ? Theme.gem(best.gem(), 16) : CardView.prism(16));
        setGoal(colorPoints, bestPoints + " / " + colorGoal + " in one colour", bestPoints, colorGoal);

        for (Map.Entry<Token, Label> e : tokenCounts.entrySet()) {
            int n = player.tokens().get(e.getKey());
            e.getValue().setText(Integer.toString(n));
            tokenChips.get(e.getKey()).setOpacity(n == 0 ? 0.3 : 1);
        }
        tokenTotal.setText(DuelRules.countedTokens(player) + "/" + DuelRules.MAX_TOKENS + " tokens");
        for (Token t : Token.COLORS) {
            bonusCounts.get(t).setText(Integer.toString(player.bonuses().get(t)));
            int pts = player.pointsOf(t);
            pointsByColor.get(t).setText(pts == 0 ? "" : pts == 1 ? "1 pt" : pts + " pts");
        }

        for (int i = 0; i < reserved.size(); i++) {
            DuelSlot slot = reserved.get(i);
            if (i < player.reserved().size()) {
                DuelPlayer.Reserved r = player.reserved().get(i);
                if (r.blind() && !showHidden) {
                    slot.show("hidden" + r.card().id(), () -> DuelCardView.hidden(r.card().level()), false);
                } else {
                    slot.show("card" + r.card().id(), () -> DuelCardView.of(r.card()), false);
                }
            } else {
                slot.clear();
            }
            boolean usable = i < DuelRules.reserveLimit(player);
            slot.setOpacity(usable ? 1 : 0.35);
        }

        if (!player.royals().equals(shownRoyals)) {
            shownRoyals = player.royals();
            royals.getChildren().clear();
            for (Royal royal : player.royals()) {
                royals.getChildren().add(medal(royal));
            }
        }
        if (counterfeiterModule && (!player.counterfeiters().equals(shownCounterfeiters) || !used.equals(shownUsed))) {
            shownCounterfeiters = player.counterfeiters();
            shownUsed = Set.copyOf(used);
            counterfeiters.getChildren().clear();
            for (Counterfeiter cf : player.counterfeiters()) {
                Label chip = new Label(cf.name());
                chip.setGraphic(DuelPieces.token(Token.GLASS, 16));
                chip.getStyleClass().add("cf-chip");
                if (used.contains(cf.id())) {
                    chip.getStyleClass().add("used");
                }
                Tooltip.install(chip, new Tooltip(cf.name() + ": " + cf.power().text()
                        + (used.contains(cf.id()) ? "\n(used this turn)" : "")));
                counterfeiters.getChildren().add(chip);
            }
        }
        setCurrent(current);
    }

    /** A royal card in a player's area: a crown and its points. */
    private static Node medal(Royal royal) {
        Label points = new Label(Integer.toString(royal.points()));
        points.getStyleClass().add("royal-medal-points");
        VBox medal = new VBox(0, DuelPieces.crown(24), points);
        medal.setAlignment(Pos.CENTER);
        medal.getStyleClass().add("royal-medal");
        Tooltip.install(medal, new Tooltip(royal.name() + " (" + royal.points() + " prestige)"
                + (royal.power() == Royal.Power.NONE ? "" : "\n" + royal.power().text())));
        return medal;
    }

    private static void setGoal(Label label, String text, int value, int goal) {
        if (!text.equals(label.getText())) {
            boolean grew = label.getText() != null && !label.getText().isEmpty();
            label.setText(text);
            if (grew) {
                Effects.pulse(label, 1.2);
            }
        }
        double ratio = value / (double) goal;
        label.getStyleClass().removeAll("near", "close");
        if (ratio >= 0.8) {
            label.getStyleClass().add("close");
        } else if (ratio >= 0.6) {
            label.getStyleClass().add("near");
        }
    }

    private void setCurrent(boolean current) {
        Color color = Theme.seatColor(seat);
        if (current && !getStyleClass().contains("current")) {
            getStyleClass().add("current");
            setStyle("-fx-border-color: " + Theme.rgba(color) + ";");
        } else if (!current && getStyleClass().contains("current")) {
            getStyleClass().remove("current");
            setStyle("-fx-border-color: " + Theme.rgba(color.deriveColor(0, 1, 1, 0.4)) + ";");
        }
    }

    Node tokenNode(Token token) {
        Node chip = tokenChips.get(token);
        return chip == null ? this : chip;
    }

    /** Where cards of a colour go; colourless cards go to the middle of the row. */
    Node bonusNode(Token color) {
        return color == null ? bonusNodes.get(Token.GREEN) : bonusNodes.get(color);
    }

    Node privilegesNode() {
        return privileges;
    }

    Node royalsNode() {
        return royals;
    }

    Node counterfeitersNode() {
        return counterfeiterModule ? counterfeiters : this;
    }

    Node reservedNode(int index) {
        return reserved.get(Math.min(index, reserved.size() - 1));
    }
}
