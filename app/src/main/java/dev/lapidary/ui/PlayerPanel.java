package dev.lapidary.ui;

import dev.lapidary.core.CardKind;
import dev.lapidary.core.City;
import dev.lapidary.core.Expansion;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Gem;
import dev.lapidary.core.Patron;
import dev.lapidary.core.PlayerState;
import dev.lapidary.core.Reservation;
import dev.lapidary.core.Rules;
import dev.lapidary.core.TradingPost;
import dev.lapidary.session.Seat;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One player's tableau: points and progress, card bonuses, tokens, reserved cards and patrons.
 * The panel is created once per seat and updated in place; its size never changes.
 */
final class PlayerPanel extends VBox {

    static final double WIDTH = 384;
    static final double HEIGHT = 150;
    /** Extra height of the strip that shows the modules' pieces: posts, Orient gold, strongholds. */
    static final double EXTRAS_HEIGHT = 26;
    private static final double MINI_SCALE = 40 / CardView.WIDTH;
    private static final double BAR_WIDTH = WIDTH - 20;

    private final int seat;
    private final Set<Expansion> modules;
    private final double height;
    private final Label target = new Label();
    private final Map<TradingPost, Label> postBadges = new EnumMap<>(TradingPost.class);
    private final Label goldCards = new Label();
    private final HBox strongholds = new HBox(2);
    private final Label cityNote = new Label();
    private final Label name = new Label();
    private final Label detail = new Label();
    private final Label points = new Label();
    private final HBox patrons = new HBox(3);
    private final Rectangle barFill = new Rectangle(0, 6);
    private final Map<Gem, Label> bonusLabels = new EnumMap<>(Gem.class);
    private final Map<Gem, Node> bonusNodes = new EnumMap<>(Gem.class);
    private final Map<Gem, TokenView> tokens = new EnumMap<>(Gem.class);
    private final List<StackPane> reserveSlots = new ArrayList<>();
    private final DropShadow glow = new DropShadow(0, Color.TRANSPARENT);
    private final Timeline glowPulse;

    private int shownPoints = -1;
    private List<Reservation> shownReserve = List.of();
    private boolean shownHidden;
    private int shownPatrons = -1;

    PlayerPanel(int seat, Set<Expansion> modules) {
        super(6);
        this.seat = seat;
        this.modules = Set.copyOf(modules);
        this.height = HEIGHT + (modules.isEmpty() ? 0 : EXTRAS_HEIGHT);
        getStyleClass().add("player-panel");
        setPadding(new Insets(8, 10, 8, 10));
        setMinSize(WIDTH, height);
        setPrefSize(WIDTH, height);
        setMaxSize(WIDTH, height);
        Color seatColor = Theme.seatColor(seat);
        setBorderColor(false);

        // Header: avatar, name, patrons, points.
        Circle avatar = new Circle(17, seatColor);
        avatar.setStroke(seatColor.darker());
        Label initial = new Label();
        initial.getStyleClass().add("avatar-initial");
        initial.textProperty().bind(name.textProperty().map(n -> n.isEmpty() ? "?" : n.substring(0, 1).toUpperCase()));
        StackPane avatarNode = new StackPane(avatar, initial);
        avatarNode.setMinSize(34, 34);
        avatarNode.setMaxSize(34, 34);
        name.getStyleClass().add("player-name");
        name.setMaxWidth(170);
        detail.getStyleClass().add("player-kind");
        VBox names = new VBox(0, name, detail);
        names.setAlignment(Pos.CENTER_LEFT);
        Region grow = new Region();
        HBox.setHgrow(grow, Priority.ALWAYS);
        patrons.setAlignment(Pos.CENTER_RIGHT);
        points.getStyleClass().add("player-points");
        points.setFont(Font.font("Georgia", FontWeight.BOLD, 26));
        points.setMinWidth(34);
        points.setAlignment(Pos.CENTER_RIGHT);
        target.setText("/" + Rules.WINNING_POINTS);
        target.getStyleClass().add("player-kind");
        HBox header = new HBox(8, avatarNode, names, grow, patrons, points, target);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setMinHeight(36);
        header.setMaxHeight(36);

        // Progress towards the winning score.
        Rectangle track = new Rectangle(BAR_WIDTH, 6, Color.color(1, 1, 1, 0.1));
        track.setArcWidth(6);
        track.setArcHeight(6);
        barFill.setArcWidth(6);
        barFill.setArcHeight(6);
        barFill.setFill(seatColor);
        Pane bar = new Pane(track, barFill);
        bar.setMinSize(BAR_WIDTH, 6);
        bar.setMaxSize(BAR_WIDTH, 6);

        // Body: bonuses and tokens per gem, then reserved cards.
        HBox resources = new HBox(5);
        resources.setAlignment(Pos.CENTER_LEFT);
        for (Gem gem : Gem.values()) {
            resources.getChildren().add(resourceColumn(gem));
        }
        HBox reserved = new HBox(4);
        reserved.setAlignment(Pos.CENTER_RIGHT);
        for (int i = 0; i < Rules.MAX_RESERVED; i++) {
            StackPane mini = new StackPane();
            mini.getStyleClass().add("mini-slot");
            mini.setMinSize(40, 56);
            mini.setMaxSize(40, 56);
            reserveSlots.add(mini);
            reserved.getChildren().add(mini);
        }
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox body = new HBox(6, resources, spacer, reserved);
        body.setAlignment(Pos.CENTER_LEFT);

        getChildren().addAll(header, bar, body);
        if (!modules.isEmpty()) {
            getChildren().add(extras());
        }
        setEffect(glow);
        glowPulse = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(glow.radiusProperty(), 10)),
                new KeyFrame(Duration.millis(900), new KeyValue(glow.radiusProperty(), 24)));
        glowPulse.setAutoReverse(true);
        glowPulse.setCycleCount(Timeline.INDEFINITE);
    }

    /** The strip under the tableau with what the modules add. */
    private Node extras() {
        HBox strip = new HBox(8);
        strip.setAlignment(Pos.CENTER_LEFT);
        strip.setMinHeight(EXTRAS_HEIGHT - 6);
        strip.setMaxHeight(EXTRAS_HEIGHT - 6);
        strip.getStyleClass().add("player-extras");
        if (modules.contains(Expansion.TRADING_POSTS)) {
            HBox posts = new HBox(3);
            posts.setAlignment(Pos.CENTER_LEFT);
            for (TradingPost post : TradingPost.values()) {
                Label badge = new Label(switch (post) {
                    case COUNTING_HOUSE -> "CH";
                    case SCOUTS -> "Sc";
                    case MARKET -> "Mk";
                    case MINT -> "Mi";
                    case EMBASSY -> "Em";
                });
                badge.getStyleClass().add("post-badge");
                Tooltip.install(badge, new Tooltip(post.displayName() + ": " + post.power()));
                postBadges.put(post, badge);
                posts.getChildren().add(badge);
            }
            strip.getChildren().add(posts);
        }
        if (modules.contains(Expansion.ORIENT)) {
            goldCards.getStyleClass().add("extras-text");
            goldCards.setGraphic(Theme.gem(Gem.GOLD, 16));
            Tooltip.install(goldCards, new Tooltip("Orient gold cards: discard one when buying to pay 2 gold"));
            strip.getChildren().add(goldCards);
        }
        if (modules.contains(Expansion.STRONGHOLDS)) {
            strongholds.setAlignment(Pos.CENTER_LEFT);
            Tooltip.install(strongholds, new Tooltip("Strongholds not yet on the table"));
            strip.getChildren().add(strongholds);
        }
        if (modules.contains(Expansion.CITIES)) {
            cityNote.getStyleClass().add("extras-text");
            strip.getChildren().add(cityNote);
        }
        return strip;
    }

    double panelHeight() {
        return height;
    }

    /** Refreshes the module pieces, which depend on the whole table. */
    void updateModules(GameState state) {
        PlayerState player = state.player(seat);
        for (Map.Entry<TradingPost, Label> e : postBadges.entrySet()) {
            boolean owned = player.has(e.getKey());
            Label badge = e.getValue();
            if (owned && !badge.getStyleClass().contains("owned")) {
                badge.getStyleClass().add("owned");
                badge.setStyle("-fx-background-color: " + Theme.hex(Theme.seatColor(seat)) + ";");
                Effects.pulse(badge, 1.4);
            } else if (!owned) {
                badge.getStyleClass().remove("owned");
                badge.setStyle("");
            }
        }
        if (modules.contains(Expansion.ORIENT)) {
            long gold = player.purchased().stream().filter(c -> c.kind() == CardKind.DOUBLE_GOLD).count();
            goldCards.setText("×" + gold);
        }
        if (modules.contains(Expansion.STRONGHOLDS)) {
            int left = state.strongholdsInSupply(seat);
            if (strongholds.getChildren().size() != Rules.STRONGHOLDS || !Integer.valueOf(left).equals(strongholds.getUserData())) {
                strongholds.getChildren().clear();
                for (int i = 0; i < Rules.STRONGHOLDS; i++) {
                    Node castle = CardSlot.castle(Theme.seatColor(seat), 15);
                    castle.setOpacity(i < left ? 1 : 0.22);
                    strongholds.getChildren().add(castle);
                }
                strongholds.setUserData(left);
            }
        }
        if (modules.contains(Expansion.CITIES)) {
            List<String> claimed = state.cities().stream()
                    .filter(c -> c.isFulfilledBy(player.points(), player.bonuses())).map(City::name).toList();
            cityNote.setText(claimed.isEmpty() ? "No city yet" : "Claims " + String.join(", ", claimed));
            setStyleClass(cityNote, "claimed", !claimed.isEmpty());
            int nearest = state.cities().stream().mapToInt(City::points).min().orElse(Rules.WINNING_POINTS);
            target.setText("/" + nearest);
        }
    }

    private static void setStyleClass(Node node, String styleClass, boolean on) {
        if (on && !node.getStyleClass().contains(styleClass)) {
            node.getStyleClass().add(styleClass);
        } else if (!on) {
            node.getStyleClass().remove(styleClass);
        }
    }

    private Node resourceColumn(Gem gem) {
        VBox column = new VBox(3);
        column.setAlignment(Pos.CENTER);
        if (gem.isColor()) {
            Rectangle cardIcon = new Rectangle(26, 30, Theme.color(gem));
            cardIcon.setArcWidth(6);
            cardIcon.setArcHeight(6);
            cardIcon.setStroke(gem == Gem.BLACK ? Color.web("#9a92a3") : Color.color(0, 0, 0, 0.45));
            Label bonus = new Label("0");
            bonus.setFont(Font.font("System", FontWeight.BOLD, 14));
            bonus.setTextFill(Theme.ink(gem));
            StackPane card = new StackPane(cardIcon, bonus);
            card.setMinSize(26, 30);
            card.setMaxSize(26, 30);
            Tooltip.install(card, new Tooltip(gem.displayName() + " cards owned: a permanent discount"));
            bonusLabels.put(gem, bonus);
            bonusNodes.put(gem, card);
            column.getChildren().add(card);
        } else {
            Region placeholder = new Region();
            placeholder.setMinSize(26, 30);
            placeholder.setMaxSize(26, 30);
            column.getChildren().add(placeholder);
        }
        TokenView token = new TokenView(gem, 0, 28);
        Tooltip.install(token, new Tooltip(gem.displayName() + " tokens held"));
        tokens.put(gem, token);
        column.getChildren().add(token);
        return column;
    }

    /** Refreshes everything; {@code showHidden} reveals face-down reserved cards. */
    void update(PlayerState player, Seat seatInfo, boolean current, boolean showHidden) {
        name.setText(player.name());
        detail.setText(seatInfo.describeKind() + "  ·  " + player.tokens().total() + "/" + Rules.MAX_TOKENS + " tokens");
        for (Gem gem : Gem.values()) {
            tokens.get(gem).setCount(player.tokens().get(gem));
            if (gem.isColor()) {
                bonusLabels.get(gem).setText(Integer.toString(player.bonuses().get(gem)));
            }
        }
        int p = player.points();
        if (p != shownPoints) {
            if (shownPoints >= 0 && p > shownPoints) {
                Effects.pulse(points, 1.45);
            }
            shownPoints = p;
            points.setText(Integer.toString(p));
            double goal = modules.contains(Expansion.CITIES) ? Math.max(1, parseTarget()) : Rules.WINNING_POINTS;
            double width = BAR_WIDTH * Math.min(1.0, p / goal);
            new Timeline(new KeyFrame(Duration.millis(450), new KeyValue(barFill.widthProperty(), width))).play();
        }
        if (!player.reserved().equals(shownReserve) || showHidden != shownHidden) {
            shownReserve = player.reserved();
            shownHidden = showHidden;
            for (int i = 0; i < reserveSlots.size(); i++) {
                StackPane mini = reserveSlots.get(i);
                mini.getChildren().clear();
                if (i < player.reserved().size()) {
                    Reservation r = player.reserved().get(i);
                    boolean visible = showHidden || !r.blind();
                    CardView card = visible ? CardView.faceUp(r.card()) : CardView.faceDown(r.card().tier(), -1);
                    card.setScaleX(MINI_SCALE);
                    card.setScaleY(MINI_SCALE);
                    mini.getChildren().add(new Group(card));
                    if (visible && r.blind()) {
                        Tooltip.install(mini, new Tooltip(r.card().name() + " (reserved face down)"));
                    }
                }
            }
        }
        if (player.patrons().size() != shownPatrons) {
            shownPatrons = player.patrons().size();
            patrons.getChildren().clear();
            for (Patron patron : player.patrons()) {
                Circle medal = new Circle(11, Color.web("#e9c25a"));
                medal.setStroke(Color.web("#8a6427"));
                Label value = new Label(Integer.toString(patron.points()));
                value.getStyleClass().add("medal-text");
                StackPane badge = new StackPane(medal, value);
                Tooltip.install(badge, new Tooltip(patron.name() + " visited (+" + patron.points() + ")"));
                patrons.getChildren().add(badge);
            }
        }
        setCurrent(current);
    }

    private int parseTarget() {
        try {
            return Integer.parseInt(target.getText().substring(1));
        } catch (NumberFormatException e) {
            return Rules.WINNING_POINTS;
        }
    }

    private void setBorderColor(boolean current) {
        Color seatColor = Theme.seatColor(seat);
        setStyle("-fx-border-color: " + Theme.rgba(current ? seatColor : seatColor.deriveColor(0, 1, 1, 0.4)) + ";");
    }

    private void setCurrent(boolean current) {
        if (current && !getStyleClass().contains("current")) {
            getStyleClass().add("current");
            setBorderColor(true);
            glow.setColor(Theme.seatColor(seat).deriveColor(0, 1, 1, 0.8));
            glowPulse.play();
        } else if (!current && getStyleClass().contains("current")) {
            getStyleClass().remove("current");
            setBorderColor(false);
            glowPulse.stop();
            glow.setRadius(0);
            glow.setColor(Color.TRANSPARENT);
        }
    }

    /** Stops the running animations; call when the panel is discarded. */
    void dispose() {
        glowPulse.stop();
    }

    Node tokenNode(Gem gem) {
        return tokens.get(gem).chipNode();
    }

    Node bonusNode(Gem gem) {
        return gem.isColor() ? bonusNodes.get(gem) : tokens.get(gem).chipNode();
    }

    Node reserveNode(int index) {
        return reserveSlots.get(Math.max(0, Math.min(index, reserveSlots.size() - 1)));
    }

    Node patronsNode() {
        return points;
    }
}
