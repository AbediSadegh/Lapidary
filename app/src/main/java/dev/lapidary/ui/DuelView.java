package dev.lapidary.ui;

import dev.lapidary.duel.Counterfeiter;
import dev.lapidary.duel.DuelCard;
import dev.lapidary.duel.DuelMove;
import dev.lapidary.duel.DuelMove.ActivateBribe;
import dev.lapidary.duel.DuelMove.ActivateDig;
import dev.lapidary.duel.DuelMove.ActivateExtraTurn;
import dev.lapidary.duel.DuelMove.ActivateSteal;
import dev.lapidary.duel.DuelMove.Buy;
import dev.lapidary.duel.DuelMove.BuyCounterfeiter;
import dev.lapidary.duel.DuelMove.ChooseRoyal;
import dev.lapidary.duel.DuelMove.ChooseTarget;
import dev.lapidary.duel.DuelMove.Discard;
import dev.lapidary.duel.DuelMove.EndTurn;
import dev.lapidary.duel.DuelMove.Pass;
import dev.lapidary.duel.DuelMove.PickCells;
import dev.lapidary.duel.DuelMove.Replenish;
import dev.lapidary.duel.DuelMove.Reserve;
import dev.lapidary.duel.DuelMove.Steal;
import dev.lapidary.duel.DuelMove.Target;
import dev.lapidary.duel.DuelMove.TakeTokens;
import dev.lapidary.duel.DuelMove.UsePrivileges;
import dev.lapidary.duel.DuelPlayer;
import dev.lapidary.duel.DuelRules;
import dev.lapidary.duel.DuelState;
import dev.lapidary.duel.Pending;
import dev.lapidary.duel.Royal;
import dev.lapidary.duel.Token;
import dev.lapidary.duel.Tokens;
import dev.lapidary.audio.SoundEffect;
import dev.lapidary.profile.Settings;
import dev.lapidary.profile.Settings.TableColor;
import dev.lapidary.session.GameSession;
import dev.lapidary.session.LocalSession;
import dev.lapidary.session.Seat;
import dev.lapidary.session.SeatKind;
import dev.lapidary.session.SessionListener;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.ScaleTransition;
import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.beans.value.ChangeListener;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The duel screen. A duel turn is made of several moves (optional actions, the main action,
 * the effects it triggers, end-of-turn powers, returning tokens); this screen offers exactly the
 * moves the current step allows and submits them one by one.
 */
final class DuelView implements SessionListener<DuelState, DuelMove> {

    /** What clicks on the board and the cards mean, beyond the plain main action. */
    private enum Mode {
        NORMAL,
        /** Choosing the tokens to take with privileges. */
        PRIVILEGE,
        /** A Fence lets the player reserve a second card. */
        RESERVE_SECOND,
        /** Choosing the gold token taken with a reservation. */
        RESERVE_GOLD
    }

    private static final long ARMING_NANOS = 280_000_000L;
    /** Room kept beside the table for the two player panels before the table shrinks. */
    private static final double SIDE_WIDTH = 330;
    private static final Duration STAGGER = Duration.millis(70);

    private final LapidaryApp app;
    private final FxSessionBridge<DuelState, DuelMove> bridge;
    private final GameSession<DuelState, DuelMove> session;
    private final Runnable onLeave;
    private final GameView.Rematch rematch;
    /** Claude beside the game, when it is played at this computer; null otherwise. */
    private AssistantPanel assistant;
    /** Takes the seat back after the connection to an online game is lost; null for other games. */
    private final Runnable rejoin;

    private final StackPane root = new StackPane();
    private final DuelTable table;
    private final List<DuelPlayerPanel> panels = new ArrayList<>();
    private final ListView<GameView.LogEntry> log = new ListView<>();
    private final TextField chat = new TextField();
    private final Label turnChip = new Label();
    private final Label status = new Label();
    private final Circle statusDot = new Circle(6);
    private final Pane effectLayer = new Pane();
    private final Effects effects = new Effects(effectLayer);

    private final List<Integer> picked = new ArrayList<>();
    private Mode mode = Mode.NORMAL;
    private final List<Target> reserveTargets = new ArrayList<>();
    private DuelSlot openSlot;
    private long openedAt;
    private int curtainShownFor = -1;
    private int discardAskedAt = -1;
    private boolean finished;
    private boolean left;
    private final ChangeListener<Settings> settingsListener;
    private Node overlay;

    DuelView(LapidaryApp app, FxSessionBridge<DuelState, DuelMove> bridge, Runnable onLeave, GameView.Rematch rematch,
             Runnable rejoin) {
        this.app = app;
        this.bridge = bridge;
        this.session = bridge.session();
        this.onLeave = onLeave;
        this.rematch = rematch;
        this.rejoin = rejoin;
        this.table = new DuelTable(session.state().counterfeiters());
        build();
        bridge.attach(this);
        DuelState start = session.state();
        addLog(-1, start.moves() == 0
                ? "The duel begins. " + start.player(0).name() + " plays first."
                : "Duel resumed on turn " + (start.turns() + 1) + ". " + start.current().name() + " is to play.");
        settingsListener = (obs, old, now) -> applySettings(now, old);
        app.settingsProperty().addListener(settingsListener);
        applySettings(app.settings(), null);
        render(false);
    }

    Parent view() {
        return root;
    }

    /** Follows the settings that change how the table looks and moves. */
    private void applySettings(Settings now, Settings old) {
        effects.setSpeed(now.animations().durationScale());
        List<String> felt = table.view().getStyleClass();
        for (TableColor color : TableColor.values()) {
            felt.remove(color.styleClass());
        }
        felt.add(now.tableColor().styleClass());
        if (old != null && old.highlightAffordable() != now.highlightAffordable()) {
            render(false);
        }
    }

    /** A few words for a counterfeiter's power, for its card; the tooltip has the full text. */
    static String shortPower(Counterfeiter.Power power) {
        return switch (power) {
            case DISCOUNT_COLOR -> "Glassware: −2 of this colour, up to twice";
            case DISCOUNT_ANY -> "Glassware: −1 of any colour, up to twice";
            case DISCOUNT_THREE -> "2 glassware: −3 of one colour";
            case DISCOUNT_PEARL -> "Glassware: −1 pearl";
            case DOUBLE_PRIVILEGE -> "First privilege each turn takes 2 tokens";
            case EXTRA_TURN -> "End of turn: glassware + privilege to play again";
            case STEAL -> "End of turn: glassware + privilege to take a token";
            case BRIBE -> "End of turn: glassware (+1 per royal) for a royal";
            case GLASS_FREE -> "Glassware does not count toward 10";
            case CROWNS -> "2 crowns";
            case LARGE_RESERVE -> "Reserve 5 cards; 2 at once";
            case DIG -> "End of turn: 2 glassware to look at 3 cards and reserve 1";
            case MATCH_BONUS -> "Matching token: take 2, or 1 of any kind";
        };
    }

    /** A few words for a royal's power. */
    static String shortPower(Royal.Power power) {
        return switch (power) {
            case NONE -> "";
            case PRIVILEGE -> "Take a privilege";
            case EXTRA_TURN -> "Play again";
            case STEAL -> "Take a token from your opponent";
            case RESERVE_ANY -> "Reserve a card, no gold";
            case TAKE_GOLD -> "Take a gold token";
            case NINE_POINTS_COLOR -> "Win with 9 points in one colour";
            case NINE_CROWNS -> "Win with 9 crowns";
            case TAKE_COUNTERFEITER -> "Take a counterfeiter";
            case TAKE_FOUR -> "Take up to 4 alike";
            case TAKE_TWO_RANDOM -> "Draw 2 tokens from the bag";
            case TAKE_THREE -> "Take up to 3 tokens";
        };
    }

    // ---------------------------------------------------------------- building

    private void build() {
        root.getStyleClass().add("game-root");
        DuelState state = session.state();
        for (int i = 0; i < state.players().size(); i++) {
            panels.add(new DuelPlayerPanel(i, state.counterfeiters()));
        }
        wire();

        log.getStyleClass().add("log");
        log.setFocusTraversable(false);
        log.setCellFactory(list -> new GameView.LogCell());
        chat.getStyleClass().add("chat");
        chat.setPromptText("Chat… (Enter to send)");
        chat.setOnAction(e -> {
            String text = chat.getText().strip();
            if (!text.isEmpty()) {
                session.sendChat(text);
                chat.clear();
            }
        });
        chat.setVisible(session.seats().stream().anyMatch(s -> s.kind() == SeatKind.REMOTE));

        BorderPane layout = new BorderPane();
        layout.setTop(topBar());
        layout.setCenter(new GameLayout(table.view(), table.width, table.height, panels,
                DuelPlayerPanel.WIDTH, panels.getFirst().panelHeight(), SIDE_WIDTH, side(), chat));
        effectLayer.setMouseTransparent(true);
        effectLayer.setPickOnBounds(false);
        root.getChildren().addAll(layout, effectLayer);

        root.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (openSlot != null && !isInside(e.getTarget(), openSlot)) {
                closeCardActions();
            }
        });
        root.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                closeCardActions();
                if (!picked.isEmpty() || mode != Mode.NORMAL) {
                    resetInteraction();
                    render(false);
                }
            }
        });
    }

    private Region topBar() {
        Label title = new Label("Lapidary Duel");
        title.getStyleClass().add("game-title");
        Label module = new Label("The Counterfeiters");
        module.getStyleClass().add("round-chip");
        module.setVisible(session.state().counterfeiters());
        module.setManaged(session.state().counterfeiters());
        HBox gems = new HBox(2);
        gems.setAlignment(Pos.CENTER);
        for (Token t : Token.values()) {
            if (t != Token.GLASS || session.state().counterfeiters()) {
                gems.getChildren().add(DuelPieces.token(t, 16));
            }
        }
        turnChip.getStyleClass().add("round-chip");
        status.getStyleClass().add("status");
        status.setGraphic(statusDot);
        status.setGraphicTextGap(8);
        Region grow = new Region();
        HBox.setHgrow(grow, Priority.ALWAYS);
        Button settings = new Button("Settings");
        settings.setFocusTraversable(false);
        settings.setOnAction(e -> app.showSettings());
        Button rules = new Button("Rules");
        rules.setFocusTraversable(false);
        rules.setOnAction(e -> RulesDialog.show(app.stage(), session.ruleset().mode()));
        Button leave = new Button("Leave game");
        leave.setFocusTraversable(false);
        leave.setOnAction(e -> confirmLeave());
        HBox top = new HBox(14, gems, title, module, turnChip, status, grow, SoundToggle.create(app), settings, rules,
                leave);
        top.setAlignment(Pos.CENTER_LEFT);
        top.setPadding(new Insets(8, 16, 8, 16));
        top.setMinHeight(48);
        top.setMaxHeight(48);
        top.getStyleClass().add("top-bar");
        return top;
    }

    private void wire() {
        for (BoardCell cell : table.cells) {
            cell.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY) {
                    cellClicked(cell.index());
                }
            });
        }
        for (int level = 1; level <= 3; level++) {
            int l = level;
            List<DuelSlot> row = table.pyramid.get(level - 1);
            for (int i = 0; i < row.size(); i++) {
                int index = i;
                DuelSlot slot = row.get(i);
                slot.setOnMouseClicked(e -> pyramidClicked(l, index, slot, e));
            }
            DuelSlot deck = table.decks[level - 1];
            deck.setOnMouseClicked(e -> deckClicked(l, deck, e));
        }
        for (int i = 0; i < table.royals.size(); i++) {
            int index = i;
            table.royals.get(i).setOnMouseClicked(e -> royalClicked(index));
        }
        for (int i = 0; i < table.market.size(); i++) {
            int index = i;
            DuelSlot slot = table.market.get(i);
            slot.setOnMouseClicked(e -> marketClicked(index, slot, e));
        }
        if (table.marketDeck != null) {
            table.marketDeck.setOnMouseClicked(e -> marketDeckClicked());
        }
        for (int seat = 0; seat < panels.size(); seat++) {
            List<DuelSlot> minis = panels.get(seat).reserved;
            for (int i = 0; i < minis.size(); i++) {
                int s = seat;
                int index = i;
                minis.get(i).setOnMouseClicked(e -> reservedClicked(s, index));
            }
        }
    }

    // ---------------------------------------------------------------- rendering

    private boolean myTurn() {
        return session.awaitingLocalTurn() && !session.state().isGameOver();
    }

    private void render(boolean animate) {
        DuelState s = session.state();
        List<Seat> seats = session.seats();
        boolean myTurn = myTurn();
        int viewer = session.viewerSeat();
        boolean viewerLocal = seats.get(viewer).kind() == SeatKind.LOCAL_HUMAN;
        boolean highlight = app.settings().highlightAffordable();
        Optional<Pending> pending = myTurn ? s.nextPending() : Optional.empty();
        if (!myTurn) {
            resetInteraction();
            closeCardActions();
        }
        boolean main = myTurn && pending.isEmpty() && s.phase() == DuelState.Phase.MAIN;
        boolean plain = main && mode == Mode.NORMAL;
        DuelPlayer me = s.player(viewer);

        // Board.
        Set<Integer> clickable = clickableCells(s, myTurn, pending);
        for (BoardCell cell : table.cells) {
            cell.setToken(s.cell(cell.index()), animate);
            cell.setClickable(clickable.contains(cell.index()));
            cell.setPicked(picked.contains(cell.index()));
        }
        // Royals.
        boolean choosingRoyal = pending.filter(p -> p.kind() == Pending.Kind.ROYAL).isPresent();
        for (int i = 0; i < table.royals.size(); i++) {
            DuelSlot slot = table.royals.get(i);
            if (i < s.royals().size()) {
                Royal royal = s.royals().get(i);
                slot.show("royal" + royal.id(), () -> DuelCardView.of(royal), animate);
                slot.setInteractive(choosingRoyal);
            } else {
                slot.clear();
            }
        }
        // Privileges on the table and the bag.
        if (table.tablePrivileges.getChildren().size() != DuelState.PRIVILEGES) {
            table.tablePrivileges.getChildren().clear();
            for (int i = 0; i < DuelState.PRIVILEGES; i++) {
                table.tablePrivileges.getChildren().add(DuelPieces.privilege(30));
            }
        }
        for (int i = 0; i < DuelState.PRIVILEGES; i++) {
            table.tablePrivileges.getChildren().get(i).setOpacity(i < s.tablePrivileges() ? 1 : 0.15);
        }
        table.bag.setText(s.bag().total() + " in the bag");

        // Pyramid and decks.
        boolean reserving = pending.filter(p -> p.kind() == Pending.Kind.RESERVE_ANY).isPresent()
                || (main && mode == Mode.RESERVE_SECOND);
        for (int level = 1; level <= 3; level++) {
            List<DuelCard> row = s.pyramid(level);
            List<DuelSlot> slots = table.pyramid.get(level - 1);
            for (int i = 0; i < slots.size(); i++) {
                DuelSlot slot = slots.get(i);
                DuelCard card = i < row.size() ? row.get(i) : null;
                if (card == null) {
                    slot.clear();
                    continue;
                }
                slot.show("card" + card.id(), () -> DuelCardView.of(card), animate);
                slot.setInteractive(plain || reserving);
                slot.setAffordable(highlight && viewerLocal && DuelRules.canBuy(me, card));
                slot.setSelected(reserveTargets.contains(new Target.PyramidCard(card.id())));
            }
            DuelSlot deck = table.decks[level - 1];
            int remaining = s.deck(level).size();
            if (remaining == 0) {
                deck.clear();
            } else {
                int l = level;
                deck.showBack("back" + level, () -> DuelCardView.back(l, remaining), remaining);
                deck.setInteractive((plain && DuelRules.canReserve(s)) || reserving);
            }
        }
        // Counterfeiters.
        boolean takingCounterfeiter = pending.filter(p -> p.kind() == Pending.Kind.TAKE_COUNTERFEITER).isPresent();
        for (int i = 0; i < table.market.size(); i++) {
            DuelSlot slot = table.market.get(i);
            Counterfeiter cf = i < s.market().size() ? s.market().get(i) : null;
            if (cf == null) {
                slot.clear();
                continue;
            }
            slot.show("cf" + cf.id(), () -> DuelCardView.of(cf), animate);
            slot.setInteractive(plain || takingCounterfeiter);
            slot.setAffordable(highlight && viewerLocal && DuelRules.canBuy(me, cf));
        }
        if (table.marketDeck != null) {
            if (s.marketDeck().isEmpty()) {
                table.marketDeck.clear();
            } else {
                int n = s.marketDeck().size();
                table.marketDeck.showBack("cfback", () -> DuelCardView.marketBack(n), n);
                table.marketDeck.setInteractive(takingCounterfeiter);
            }
        }
        // Players.
        for (int i = 0; i < panels.size(); i++) {
            boolean current = i == s.currentPlayer() && !s.isGameOver();
            boolean own = i == viewer && viewerLocal;
            DuelPlayerPanel panel = panels.get(i);
            panel.update(s.player(i), seats.get(i), current, own,
                    i == s.currentPlayer() ? s.usedCounterfeiters() : Set.of());
            for (int r = 0; r < panel.reserved.size(); r++) {
                DuelSlot slot = panel.reserved.get(r);
                boolean has = r < s.player(i).reserved().size();
                slot.setInteractive(own && plain && has && i == s.currentPlayer());
                slot.setAffordable(highlight && own && has
                        && DuelRules.canBuy(s.player(i), s.player(i).reserved().get(r).card()));
            }
            setClass(panel, "viewer", own);
        }
        renderTopBar(s, seats, myTurn);
        renderActions(s, seats, myTurn, pending);
        maybeShowCurtain(s, myTurn, viewer);
        maybeAskDiscard(s, myTurn, pending);
    }

    private Set<Integer> clickableCells(DuelState s, boolean myTurn, Optional<Pending> pending) {
        Set<Integer> cells = new HashSet<>();
        if (!myTurn) {
            return cells;
        }
        if (pending.isPresent()) {
            Pending p = pending.get();
            switch (p.kind()) {
                case TAKE_MATCHING -> cells.addAll(DuelRules.cellsWhere(s, t -> t == p.color()
                        || (DuelRules.matchBonusAvailable(s) && DuelRules.isTakeable(t))));
                case TAKE_GOLD -> cells.addAll(DuelRules.cellsWhere(s, t -> t == Token.GOLD));
                case TAKE_FOUR, TAKE_THREE -> cells.addAll(DuelRules.cellsWhere(s, DuelRules::isTakeable));
                default -> {
                    // no board choice
                }
            }
            return cells;
        }
        if (s.phase() != DuelState.Phase.MAIN) {
            return cells;
        }
        switch (mode) {
            case RESERVE_GOLD -> cells.addAll(DuelRules.cellsWhere(s, t -> t == Token.GOLD));
            case PRIVILEGE -> cells.addAll(DuelRules.cellsWhere(s, DuelRules::isTakeable));
            case NORMAL -> {
                if (!DuelRules.mustReplenish(s)) {
                    cells.addAll(DuelRules.cellsWhere(s, DuelRules::isTakeable));
                    if (DuelRules.canReserve(s)) {
                        cells.addAll(DuelRules.cellsWhere(s, t -> t == Token.GOLD));
                    }
                }
            }
            case RESERVE_SECOND -> {
                // cards only
            }
        }
        return cells;
    }

    private void renderTopBar(DuelState s, List<Seat> seats, boolean myTurn) {
        turnChip.setText("Turn " + (s.turns() + 1));
        int current = s.currentPlayer();
        statusDot.setFill(Theme.seatColor(s.isGameOver() ? Math.max(0, s.winner()) : current));
        if (s.isGameOver()) {
            status.setText(s.player(s.winner()).name() + " wins");
        } else if (myTurn) {
            status.setText(localHumans() > 1 ? s.player(current).name() + ", your turn" : "Your turn");
        } else {
            Seat seat = seats.get(current);
            status.setText(s.player(current).name() + (seat.kind() == SeatKind.AI ? " is thinking…" : " is playing…"));
        }
    }

    // ---------------------------------------------------------------- the action panel

    private void renderActions(DuelState s, List<Seat> seats, boolean myTurn, Optional<Pending> pending) {
        table.buttons.getChildren().clear();
        DuelPlayer me = s.current();
        if (s.isGameOver()) {
            table.title.setText("The duel is over");
            table.hint.setText(s.player(s.winner()).name() + " wins with "
                    + DuelRules.victory(s.player(s.winner())).orElse("the victory") + ".");
            return;
        }
        if (!myTurn) {
            table.title.setText(me.name() + "'s turn");
            table.hint.setText(seats.get(s.currentPlayer()).kind() == SeatKind.AI
                    ? "The computer is choosing its move." : "Waiting for " + me.name() + ".");
            return;
        }
        if (pending.isPresent()) {
            renderPending(s, pending.get());
            return;
        }
        switch (s.phase()) {
            case MAIN -> renderMain(s);
            case END -> {
                table.title.setText("End of your turn");
                table.hint.setText("You may use your counterfeiters' powers now, or end your turn.");
                for (Counterfeiter cf : DuelRules.activatable(s)) {
                    table.addButton(cf.name() + ": " + activationLabel(cf), false, () -> activate(cf));
                }
                table.addButton("End turn", true, () -> submit(new EndTurn()));
            }
            case DISCARD -> {
                table.title.setText("Too many tokens");
                table.hint.setText("You hold " + DuelRules.countedTokens(me) + " tokens; return "
                        + DuelRules.excessTokens(s) + " to the bag.");
                table.addButton("Return tokens…", true, this::askDiscard);
            }
        }
    }

    private void renderPending(DuelState s, Pending p) {
        DuelPlayer me = s.current();
        switch (p.kind()) {
            case TAKE_MATCHING -> {
                boolean bonus = DuelRules.matchBonusAvailable(s);
                table.title.setText("Take a " + p.color().displayName());
                table.hint.setText(bonus
                        ? "Click 1 or 2 " + p.color().displayName() + " tokens on the board, or 1 token of another kind (not gold)."
                        : "Click a " + p.color().displayName() + " token on the board.");
                Button take = table.addButton(takeLabel(), true, () -> submit(new PickCells(List.copyOf(picked))));
                take.setDisable(picked.isEmpty());
            }
            case STEAL -> {
                DuelPlayer other = s.opponent();
                table.title.setText("Take a token from " + other.name());
                table.hint.setText("Choose one of your opponent's tokens (not gold).");
                for (Token t : Token.values()) {
                    if (t != Token.GOLD && other.tokens().get(t) > 0) {
                        Button b = table.addButton(t.displayName(), false, () -> submit(new Steal(t)));
                        b.setGraphic(DuelPieces.token(t, 18));
                    }
                }
            }
            case ROYAL -> {
                table.title.setText("Choose a royal");
                table.hint.setText("You reached " + me.crowns() + " crowns. Click one of the royal cards above the board.");
            }
            case RESERVE_ANY -> {
                table.title.setText("Reserve a card");
                table.hint.setText("Click a card in the pyramid or a deck. You take no gold for it.");
            }
            case TAKE_GOLD -> {
                table.title.setText("Take a gold token");
                table.hint.setText("Click a gold token on the board.");
            }
            case TAKE_COUNTERFEITER -> {
                table.title.setText("Take a counterfeiter");
                table.hint.setText("Click a counterfeiter in the market, or its deck, to take it for free.");
            }
            case TAKE_FOUR -> {
                table.title.setText("Take up to 4 tokens of one kind");
                table.hint.setText("Click up to 4 tokens of the same kind on the board (not gold), anywhere.");
                table.addButton(picked.isEmpty() ? "Take none" : takeLabel(), true,
                        () -> submit(new PickCells(List.copyOf(picked))));
            }
            case TAKE_THREE -> {
                table.title.setText("Take up to 3 tokens");
                table.hint.setText("Click up to 3 tokens on the board (not gold), anywhere.");
                table.addButton(picked.isEmpty() ? "Take none" : takeLabel(), true,
                        () -> submit(new PickCells(List.copyOf(picked))));
            }
        }
        if (!picked.isEmpty()) {
            table.addButton("Clear", false, () -> {
                picked.clear();
                render(false);
            });
        }
    }

    private void renderMain(DuelState s) {
        DuelPlayer me = s.current();
        switch (mode) {
            case PRIVILEGE -> {
                int bonus = DuelRules.privilegeBonus(s);
                int max = me.privileges() + bonus;
                table.title.setText("Use privileges");
                table.hint.setText("Click up to " + max + " token" + (max == 1 ? "" : "s")
                        + " anywhere on the board (not gold). Each costs a privilege"
                        + (bonus > 0 ? "; your Forged Charter adds one token." : "."));
                int count = Math.max(1, picked.size() - bonus);
                Button take = table.addButton(picked.isEmpty() ? "Take" : "Take " + picked.size() + " for "
                        + count + " privilege" + (count == 1 ? "" : "s"), true, this::usePrivileges);
                take.setDisable(picked.isEmpty());
                table.addButton("Cancel", false, () -> {
                    resetInteraction();
                    render(false);
                });
                return;
            }
            case RESERVE_SECOND -> {
                table.title.setText("Reserve a second card?");
                table.hint.setText("Your Fence lets you reserve two cards with one gold. Click another card or a deck.");
                table.addButton("Only this one", true, this::finishReserve);
                table.addButton("Cancel", false, () -> {
                    resetInteraction();
                    render(false);
                });
                return;
            }
            case RESERVE_GOLD -> {
                table.title.setText("Take a gold token");
                table.hint.setText("Click the gold token you take with the reservation.");
                table.addButton("Cancel", false, () -> {
                    resetInteraction();
                    render(false);
                });
                return;
            }
            case NORMAL -> {
                // below
            }
        }
        table.title.setText("Your turn");
        if (DuelRules.mustReplenish(s)) {
            table.hint.setText("No action is possible: refill the board from the bag first.");
        } else if (DuelRules.canPass(s)) {
            table.hint.setText("No action is possible and the bag is empty: you pass.");
        } else if (isGoldPicked(s)) {
            table.hint.setText("Gold chosen: click a card in the pyramid or a deck to reserve it.");
        } else if (picked.isEmpty()) {
            table.hint.setText("Optional first: use privileges or refill the board. Then take up to 3 tokens in "
                    + "a line (click them), reserve a card with a gold, or buy a card.");
        } else {
            table.hint.setText(DuelRules.isLine(picked)
                    ? "Take these tokens, or click more in the same line."
                    : "The tokens must be next to each other in one row, column or diagonal, with no gaps.");
        }
        if (!picked.isEmpty() && !isGoldPicked(s)) {
            Button take = table.addButton(takeLabel(), true, () -> submit(new TakeTokens(List.copyOf(picked))));
            take.setDisable(!DuelRules.isLine(picked));
        }
        if (!picked.isEmpty()) {
            table.addButton("Clear", false, () -> {
                picked.clear();
                render(false);
            });
        }
        if (DuelRules.canUsePrivileges(s)) {
            Button b = table.addButton("Use privilege" + (me.privileges() == 1 ? "" : "s"), false, () -> {
                picked.clear();
                mode = Mode.PRIVILEGE;
                render(false);
            });
            b.setGraphic(DuelPieces.privilege(18));
        }
        if (DuelRules.canReplenish(s)) {
            table.addButton("Refill the board", DuelRules.mustReplenish(s), this::replenish);
        }
        if (DuelRules.canPass(s)) {
            table.addButton("Pass", true, () -> submit(new Pass()));
        }
    }

    private String takeLabel() {
        return "Take " + picked.size() + " token" + (picked.size() == 1 ? "" : "s");
    }

    private static String activationLabel(Counterfeiter cf) {
        return switch (cf.power()) {
            case EXTRA_TURN -> "play again";
            case STEAL -> "take a token";
            case BRIBE -> "take a royal";
            case DIG -> "look at 3 cards";
            default -> cf.power().text();
        };
    }

    // ---------------------------------------------------------------- clicks

    private void cellClicked(int cell) {
        DuelState s = session.state();
        if (!myTurn()) {
            return;
        }
        closeCardActions();
        Token token = s.cell(cell);
        Optional<Pending> pending = s.nextPending();
        if (pending.isPresent()) {
            switch (pending.get().kind()) {
                case TAKE_GOLD -> {
                    if (token == Token.GOLD) {
                        submit(new PickCells(List.of(cell)));
                    }
                }
                case TAKE_MATCHING -> toggle(cell, DuelRules.isTakeable(token), DuelRules.matchBonusAvailable(s) ? 2 : 1);
                case TAKE_FOUR -> toggle(cell, DuelRules.isTakeable(token)
                        && picked.stream().allMatch(c -> s.cell(c) == token), 4);
                case TAKE_THREE -> toggle(cell, DuelRules.isTakeable(token), 3);
                default -> {
                    // the board plays no part
                }
            }
            return;
        }
        if (s.phase() != DuelState.Phase.MAIN) {
            return;
        }
        switch (mode) {
            case RESERVE_GOLD -> {
                if (token == Token.GOLD) {
                    submit(new Reserve(cell, List.copyOf(reserveTargets)));
                }
            }
            case PRIVILEGE -> toggle(cell, DuelRules.isTakeable(token),
                    s.current().privileges() + DuelRules.privilegeBonus(s));
            case NORMAL -> {
                if (token == Token.GOLD) {
                    if (!DuelRules.canReserve(s)) {
                        showProblem(s.current().reserved().size() >= DuelRules.reserveLimit(s.current())
                                ? "Your reserve is full." : "Gold is only taken by reserving a card.");
                        return;
                    }
                    boolean same = picked.equals(List.of(cell));
                    picked.clear();
                    if (!same) {
                        picked.add(cell);
                    }
                    app.sound(SoundEffect.SELECT);
                    render(false);
                } else {
                    if (isGoldPicked(s)) {
                        picked.clear();
                    }
                    toggle(cell, DuelRules.isTakeable(token), 3);
                }
            }
            case RESERVE_SECOND -> {
                // waiting for a card
            }
        }
    }

    private void toggle(int cell, boolean allowed, int max) {
        if (picked.contains(cell)) {
            picked.remove(Integer.valueOf(cell));
            app.sound(SoundEffect.SELECT);
        } else if (allowed) {
            if (picked.size() >= max) {
                if (max == 1) {
                    picked.clear();
                } else {
                    showProblem("You may take at most " + max + " tokens.");
                    return;
                }
            }
            picked.add(cell);
            app.sound(SoundEffect.SELECT);
        }
        render(false);
    }

    private boolean isGoldPicked(DuelState s) {
        return picked.size() == 1 && s.cell(picked.getFirst()) == Token.GOLD;
    }

    private void pyramidClicked(int level, int index, DuelSlot slot, MouseEvent event) {
        DuelState s = session.state();
        if (!myTurn() || event.getButton() != MouseButton.PRIMARY) {
            return;
        }
        List<DuelCard> row = s.pyramid(level);
        DuelCard card = index < row.size() ? row.get(index) : null;
        if (card == null) {
            return;
        }
        Optional<Pending> pending = s.nextPending();
        if (pending.isPresent()) {
            if (pending.get().kind() == Pending.Kind.RESERVE_ANY) {
                submit(new ChooseTarget(new Target.PyramidCard(card.id())));
            }
            return;
        }
        if (s.phase() != DuelState.Phase.MAIN) {
            return;
        }
        if (mode == Mode.RESERVE_SECOND) {
            Target target = new Target.PyramidCard(card.id());
            if (!reserveTargets.contains(target)) {
                reserveTargets.add(target);
                finishReserve();
            }
            return;
        }
        if (mode != Mode.NORMAL) {
            return;
        }
        if (event.getClickCount() == 2 && DuelRules.canBuy(s.current(), card) && !DuelRules.mustReplenish(s)) {
            closeCardActions();
            buy(card);
            return;
        }
        if (isGoldPicked(s) && DuelRules.canReserve(s)) {
            startReserve(new Target.PyramidCard(card.id()));
            return;
        }
        VBox box = actionBox();
        DuelPlayer me = s.current();
        if (DuelRules.mustReplenish(s)) {
            box.getChildren().add(warn("Refill the board first"));
        } else {
            if (DuelRules.canBuy(me, card)) {
                Button buy = armedButton("Buy", () -> buy(card));
                buy.getStyleClass().add("primary");
                box.getChildren().add(buy);
                Tokens pay = DuelRules.paymentOptions(me, card.cost()).getFirst();
                box.getChildren().add(note(pay.isEmpty() ? "free with your bonuses" : "you pay"));
                if (!pay.isEmpty()) {
                    box.getChildren().add(DuelPieces.chips(pay, 15));
                }
            } else if (card.isJoker() && me.bonuses().total() == 0) {
                box.getChildren().add(warn("Needs a card with a bonus first"));
            } else {
                Tokens owed = DuelRules.owed(me, card.cost());
                box.getChildren().addAll(warn("Can't afford yet"), note("after bonuses:"), DuelPieces.chips(owed, 15));
            }
            if (DuelRules.canReserve(s)) {
                box.getChildren().add(armedButton("Reserve", () -> startReserve(new Target.PyramidCard(card.id()))));
            }
        }
        box.getChildren().add(cancelButton());
        openCardActions(slot, box);
    }

    private void deckClicked(int level, DuelSlot slot, MouseEvent event) {
        DuelState s = session.state();
        if (!myTurn() || event.getButton() != MouseButton.PRIMARY || s.deck(level).isEmpty()) {
            return;
        }
        Optional<Pending> pending = s.nextPending();
        if (pending.isPresent()) {
            if (pending.get().kind() == Pending.Kind.RESERVE_ANY) {
                submit(new ChooseTarget(new Target.Deck(level)));
            }
            return;
        }
        if (s.phase() != DuelState.Phase.MAIN) {
            return;
        }
        if (mode == Mode.RESERVE_SECOND) {
            long same = reserveTargets.stream().filter(t -> t.equals(new Target.Deck(level))).count();
            if (s.deck(level).size() > same) {
                reserveTargets.add(new Target.Deck(level));
                finishReserve();
            }
            return;
        }
        if (mode != Mode.NORMAL || !DuelRules.canReserve(s)) {
            if (mode == Mode.NORMAL) {
                showProblem(DuelRules.cellsWhere(s, t -> t == Token.GOLD).isEmpty()
                        ? "There is no gold on the board to reserve with." : "You cannot reserve now.");
            }
            return;
        }
        if (isGoldPicked(s)) {
            startReserve(new Target.Deck(level));
            return;
        }
        VBox box = actionBox();
        box.getChildren().add(note("Top card of deck " + DuelTable.deckLabel(level).substring(5)));
        Button reserve = armedButton("Reserve blind", () -> startReserve(new Target.Deck(level)));
        reserve.getStyleClass().add("primary");
        box.getChildren().addAll(reserve, cancelButton());
        openCardActions(slot, box);
    }

    private void royalClicked(int index) {
        DuelState s = session.state();
        if (!myTurn() || index >= s.royals().size()) {
            return;
        }
        if (s.nextPending().filter(p -> p.kind() == Pending.Kind.ROYAL).isPresent()) {
            submit(new ChooseRoyal(s.royals().get(index).id()));
        }
    }

    private void marketClicked(int index, DuelSlot slot, MouseEvent event) {
        DuelState s = session.state();
        if (!myTurn() || event.getButton() != MouseButton.PRIMARY || index >= s.market().size()) {
            return;
        }
        Counterfeiter cf = s.market().get(index);
        if (cf == null) {
            return;
        }
        Optional<Pending> pending = s.nextPending();
        if (pending.isPresent()) {
            if (pending.get().kind() == Pending.Kind.TAKE_COUNTERFEITER) {
                submit(new ChooseTarget(new Target.Market(cf.id())));
            }
            return;
        }
        if (s.phase() != DuelState.Phase.MAIN || mode != Mode.NORMAL) {
            return;
        }
        DuelPlayer me = s.current();
        VBox box = actionBox();
        if (DuelRules.mustReplenish(s)) {
            box.getChildren().add(warn("Refill the board first"));
        } else if (DuelRules.canBuy(me, cf)) {
            Button buy = armedButton("Buy", () -> buyCounterfeiter(cf));
            buy.getStyleClass().add("primary");
            box.getChildren().add(buy);
            Tokens pay = DuelRules.paymentOptions(me, cf.cost()).getFirst();
            box.getChildren().addAll(note("you pay"), DuelPieces.chips(pay, 15));
        } else {
            box.getChildren().addAll(warn("Can't afford yet"), note("costs:"), DuelPieces.chips(cf.cost(), 15));
        }
        box.getChildren().add(cancelButton());
        openCardActions(slot, box);
    }

    private void marketDeckClicked() {
        DuelState s = session.state();
        if (myTurn() && s.nextPending().filter(p -> p.kind() == Pending.Kind.TAKE_COUNTERFEITER).isPresent()) {
            submit(new ChooseTarget(new Target.MarketDeck()));
        }
    }

    private void reservedClicked(int seat, int index) {
        DuelState s = session.state();
        if (!myTurn() || seat != s.currentPlayer() || seat != session.viewerSeat() || !s.pending().isEmpty()
                || s.phase() != DuelState.Phase.MAIN || mode != Mode.NORMAL) {
            return;
        }
        DuelPlayer me = s.current();
        if (index >= me.reserved().size()) {
            return;
        }
        DuelCard card = me.reserved().get(index).card();
        if (DuelRules.mustReplenish(s)) {
            showProblem("Refill the board first: you have no other action.");
        } else if (!DuelRules.canBuy(me, card)) {
            showProblem("You cannot afford " + card.name() + " yet.");
        } else if (confirm("Buy " + card.name() + "?", DuelCardView.of(card))) {
            buy(card);
        }
    }

    // ---------------------------------------------------------------- moves

    private void buy(DuelCard card) {
        DuelState s = session.state();
        DuelPlayer me = s.current();
        Token joker = null;
        if (card.isJoker()) {
            List<Token> colors = DuelRules.jokerColors(me);
            Optional<Token> choice = colors.size() == 1 ? Optional.of(colors.getFirst())
                    : DuelDialogs.chooseToken(app.stage(), card.name(), card.name() + " takes the colour of one of "
                    + "your bonuses. Which colour?", colors);
            if (choice.isEmpty()) {
                return;
            }
            joker = choice.get();
        }
        Optional<Tokens> pay = payment(card.name(), DuelRules.paymentOptions(me, card.cost()));
        if (pay.isPresent()) {
            submit(new Buy(card.id(), pay.get(), joker));
        }
    }

    private void buyCounterfeiter(Counterfeiter cf) {
        DuelPlayer me = session.state().current();
        payment(cf.name(), DuelRules.paymentOptions(me, cf.cost()))
                .ifPresent(pay -> submit(new BuyCounterfeiter(cf.id(), pay)));
    }

    private Optional<Tokens> payment(String what, List<Tokens> options) {
        if (options.isEmpty()) {
            showProblem("You cannot afford " + what + ".");
            return Optional.empty();
        }
        return options.size() == 1 ? Optional.of(options.getFirst())
                : DuelDialogs.choosePayment(app.stage(), what, options);
    }

    private void usePrivileges() {
        DuelState s = session.state();
        int count = Math.max(1, picked.size() - DuelRules.privilegeBonus(s));
        submit(new UsePrivileges(count, List.copyOf(picked)));
    }

    private void replenish() {
        DuelState s = session.state();
        if (!DuelRules.mustReplenish(s)) {
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "Refilling the board gives "
                    + s.opponent().name() + " a privilege. Refill it?", ButtonType.YES, ButtonType.NO);
            alert.initOwner(app.stage());
            alert.setHeaderText("Refill the board");
            if (alert.showAndWait().filter(b -> b == ButtonType.YES).isEmpty()) {
                return;
            }
        }
        submit(new Replenish());
    }

    private void startReserve(Target target) {
        closeCardActions();
        DuelState s = session.state();
        DuelPlayer me = s.current();
        reserveTargets.clear();
        reserveTargets.add(target);
        boolean fence = me.has(Counterfeiter.Power.LARGE_RESERVE)
                && me.reserved().size() + 2 <= DuelRules.reserveLimit(me) && hasSecondTarget(s, target);
        if (fence) {
            mode = Mode.RESERVE_SECOND;
            render(false);
        } else {
            finishReserve();
        }
    }

    private static boolean hasSecondTarget(DuelState s, Target first) {
        int cards = 0;
        for (int level = 1; level <= 3; level++) {
            cards += s.deck(level).size() + (int) s.pyramid(level).stream().filter(c -> c != null).count();
        }
        return cards >= 2 && first != null;
    }

    private void finishReserve() {
        DuelState s = session.state();
        List<Integer> golds = DuelRules.cellsWhere(s, t -> t == Token.GOLD);
        Integer cell = isGoldPicked(s) ? picked.getFirst() : golds.size() == 1 ? golds.getFirst() : null;
        if (cell != null) {
            submit(new Reserve(cell, List.copyOf(reserveTargets)));
        } else {
            picked.clear();
            mode = Mode.RESERVE_GOLD;
            render(false);
        }
    }

    private void activate(Counterfeiter cf) {
        DuelState s = session.state();
        switch (cf.power()) {
            case EXTRA_TURN -> submit(new ActivateExtraTurn(cf.id()));
            case STEAL -> {
                List<Token> options = new ArrayList<>();
                for (Token t : Token.values()) {
                    if (t != Token.GOLD && s.opponent().tokens().get(t) > 0) {
                        options.add(t);
                    }
                }
                DuelDialogs.chooseToken(app.stage(), cf.name(), "Take one token from " + s.opponent().name() + ".", options)
                        .ifPresent(t -> submit(new ActivateSteal(cf.id(), t)));
            }
            case BRIBE -> TurnDialogs.chooseOne(app.stage(), cf.name(), "Pay " + (1 + s.current().royals().size())
                            + " glassware for a royal.", "Take", s.royals(), DuelCardView::of, r -> "")
                    .ifPresent(r -> submit(new ActivateBribe(cf.id(), r.id())));
            case DIG -> DuelDialogs.dig(app.stage(), s)
                    .ifPresent(d -> submit(new ActivateDig(cf.id(), d.level(), d.keep(), d.swap())));
            default -> showProblem(cf.name() + " has no end-of-turn power.");
        }
    }

    private void askDiscard() {
        DuelState s = session.state();
        DuelPlayer me = s.current();
        DuelDialogs.chooseDiscard(app.stage(), me.tokens(), DuelRules.excessTokens(s),
                me.has(Counterfeiter.Power.GLASS_FREE)).ifPresent(t -> submit(new Discard(t)));
    }

    /** Opens the return dialog once each time a local player goes over the limit. */
    private void maybeAskDiscard(DuelState s, boolean myTurn, Optional<Pending> pending) {
        if (myTurn && pending.isEmpty() && s.phase() == DuelState.Phase.DISCARD && overlay == null
                && discardAskedAt != s.moves()) {
            discardAskedAt = s.moves();
            PauseTransition wait = new PauseTransition(Duration.millis(400));
            wait.setOnFinished(e -> {
                if (!left && session.state().moves() == discardAskedAt && overlay == null) {
                    askDiscard();
                }
            });
            wait.play();
        }
    }

    private void submit(DuelMove move) {
        DuelState s = session.state();
        if (!myTurn()) {
            return;
        }
        Optional<String> problem = DuelRules.check(s, move);
        if (problem.isPresent()) {
            showProblem(problem.get());
            return;
        }
        resetInteraction();
        closeCardActions();
        session.submit(move);
        render(false);
    }

    private void resetInteraction() {
        picked.clear();
        reserveTargets.clear();
        mode = Mode.NORMAL;
    }

    // ---------------------------------------------------------------- card choices

    private VBox actionBox() {
        VBox box = new VBox(4);
        box.getStyleClass().add("card-actions");
        box.setAlignment(Pos.CENTER);
        box.setPadding(new Insets(6));
        box.setMinSize(DuelCardView.WIDTH, DuelCardView.HEIGHT);
        box.setMaxSize(DuelCardView.WIDTH, DuelCardView.HEIGHT);
        box.addEventHandler(MouseEvent.MOUSE_CLICKED, Event::consume);
        return box;
    }

    private Button armedButton(String text, Runnable action) {
        Button button = new Button(text);
        button.getStyleClass().add("card-action");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setFocusTraversable(false);
        button.setOnAction(e -> {
            if (System.nanoTime() - openedAt >= ARMING_NANOS) {
                action.run();
            }
        });
        return button;
    }

    private Button cancelButton() {
        Button cancel = new Button("Cancel");
        cancel.getStyleClass().add("card-action-cancel");
        cancel.setFocusTraversable(false);
        cancel.setOnAction(e -> closeCardActions());
        return cancel;
    }

    private static Label note(String text) {
        return wrapped(text, "card-action-note");
    }

    private static Label warn(String text) {
        return wrapped(text, "card-action-warn");
    }

    private static Label wrapped(String text, String styleClass) {
        Label label = new Label(text);
        label.getStyleClass().add(styleClass);
        label.setWrapText(true);
        label.setAlignment(Pos.CENTER);
        label.setMaxWidth(DuelCardView.WIDTH - 12);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    private void openCardActions(DuelSlot slot, VBox box) {
        closeCardActions();
        openSlot = slot;
        openedAt = System.nanoTime();
        slot.setActions(box);
    }

    private void closeCardActions() {
        if (openSlot != null) {
            openSlot.clearActions();
            openSlot = null;
        }
    }

    private boolean confirm(String header, Node picture) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, null, ButtonType.YES, ButtonType.NO);
        alert.initOwner(app.stage());
        alert.setHeaderText(header);
        StackPane box = new StackPane(picture);
        box.setPadding(new Insets(10));
        alert.getDialogPane().setContent(box);
        alert.getDialogPane().getStyleClass().add("lapidary-dialog");
        return alert.showAndWait().filter(b -> b == ButtonType.YES).isPresent();
    }

    private static boolean isInside(Object target, Node container) {
        for (Node n = target instanceof Node node ? node : null; n != null; n = n.getParent()) {
            if (n == container) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- session events

    @Override
    public void started(DuelState state) {
        render(false);
    }

    @Override
    public void turnPlayed(DuelState before, DuelMove move, DuelState after, List<String> lines) {
        if (left) {
            return;
        }
        int actor = before.currentPlayer();
        lines.forEach(line -> addLog(actor, line));
        // A duel turn is several moves: a tip comes when the player's whole turn is over.
        if (assistant != null && (after.currentPlayer() != actor || after.isGameOver())) {
            assistant.afterTurn(actor, after, tip -> addLog(-1, AssistantPanel.TIP + tip));
        }
        List<Flight> flights = flights(before, after);
        render(true);
        TurnSounds.duel(before, after).forEach(cue -> app.sound(cue.effect(), cue.delay()));
        for (int i = 0; i < flights.size(); i++) {
            Flight f = flights.get(i);
            Bounds to = f.to().getScene() == null ? null : effects.boundsOf(f.to());
            if (f.from() != null && to != null) {
                effects.fly(f.ghost(), f.from(), to, STAGGER.multiply(i), () -> Effects.pulse(f.to(), 1.15));
            }
        }
        announce(before, after, actor);
        if (after.isGameOver() && !finished) {
            finished = true;
            PauseTransition wait = new PauseTransition(Duration.millis(1100));
            wait.setOnFinished(e -> {
                if (!left) {
                    app.sound(TurnSounds.ending(session.seats(), List.of(after.winner())));
                    effects.confetti();
                    showGameOver(after);
                }
            });
            wait.play();
        }
    }

    /** A piece flying from where it was (read before the table changes) to where it went. */
    private record Flight(Region ghost, Bounds from, Node to) {
    }

    /** Works out what moved by comparing the states: tokens, cards, royals and counterfeiters. */
    private List<Flight> flights(DuelState before, DuelState after) {
        List<Flight> flights = new ArrayList<>();
        // Tokens taken from the board.
        for (BoardCell cell : table.cells) {
            Token t = before.cell(cell.index());
            if (t != null && after.cell(cell.index()) == null) {
                int to = gainer(before, after, t, before.currentPlayer());
                flights.add(new Flight(DuelPieces.token(t, 40), bounds(cell.chipNode()), panels.get(to).tokenNode(t)));
            }
        }
        // Tokens paid to the bag or taken by the other player.
        for (int seat = 0; seat < panels.size(); seat++) {
            for (Token t : Token.values()) {
                int lost = before.player(seat).tokens().get(t) - after.player(seat).tokens().get(t);
                int other = 1 - seat;
                int stolen = Math.max(0, after.player(other).tokens().get(t) - before.player(other).tokens().get(t));
                for (int k = 0; k < Math.min(4, lost); k++) {
                    Node target = k < stolen ? panels.get(other).tokenNode(t) : table.bagNode;
                    flights.add(new Flight(DuelPieces.token(t, 40), bounds(panels.get(seat).tokenNode(t)), target));
                }
            }
        }
        // Cards bought and reserved, royals and counterfeiters taken.
        for (int seat = 0; seat < panels.size(); seat++) {
            DuelPlayer was = before.player(seat);
            DuelPlayer now = after.player(seat);
            DuelPlayerPanel panel = panels.get(seat);
            for (DuelCard card : now.cards()) {
                if (!was.cards().contains(card)) {
                    Bounds from = bounds(table.slotOf("card" + card.id()));
                    for (int i = 0; from == null && i < was.reserved().size(); i++) {
                        if (was.reserved().get(i).card().equals(card)) {
                            from = bounds(panel.reservedNode(i));
                        }
                    }
                    flights.add(new Flight(DuelCardView.of(card), from, panel.bonusNode(now.colorOf(card))));
                }
            }
            for (int i = 0; i < now.reserved().size(); i++) {
                DuelPlayer.Reserved r = now.reserved().get(i);
                if (!was.reserved().contains(r)) {
                    Bounds from = r.blind() ? bounds(table.decks[r.card().level() - 1]) : bounds(table.slotOf("card" + r.card().id()));
                    boolean visible = !r.blind() || (seat == session.viewerSeat()
                            && session.seats().get(seat).kind() == SeatKind.LOCAL_HUMAN);
                    Region ghost = visible ? DuelCardView.of(r.card()) : DuelCardView.hidden(r.card().level());
                    flights.add(new Flight(ghost, from, panel.reservedNode(i)));
                }
            }
            for (Royal royal : now.royals()) {
                if (!was.royals().contains(royal)) {
                    flights.add(new Flight(DuelCardView.of(royal), bounds(table.slotOf("royal" + royal.id())), panel.royalsNode()));
                }
            }
            for (Counterfeiter cf : now.counterfeiters()) {
                if (!was.counterfeiters().contains(cf)) {
                    Bounds from = bounds(table.slotOf("cf" + cf.id()));
                    flights.add(new Flight(DuelCardView.of(cf), from != null ? from : bounds(table.marketDeck),
                            panel.counterfeitersNode()));
                }
            }
            int privileges = now.privileges() - was.privileges();
            for (int k = 0; k < privileges; k++) {
                Node from = before.tablePrivileges() > after.tablePrivileges() ? table.tablePrivileges
                        : panels.get(1 - seat).privilegesNode();
                flights.add(new Flight(DuelPieces.privilege(30), bounds(from), panel.privilegesNode()));
            }
        }
        return flights;
    }

    /** The player who gained a token of this kind, preferring the one who moved. */
    private static int gainer(DuelState before, DuelState after, Token t, int mover) {
        if (after.player(mover).tokens().get(t) > before.player(mover).tokens().get(t)) {
            return mover;
        }
        int other = 1 - mover;
        return after.player(other).tokens().get(t) > before.player(other).tokens().get(t) ? other : mover;
    }

    private Bounds bounds(Node node) {
        return node == null || node.getScene() == null ? null : effects.boundsOf(node);
    }

    private void announce(DuelState before, DuelState after, int actor) {
        DuelPlayer was = before.player(actor);
        DuelPlayer now = after.player(actor);
        if (now.royals().size() > was.royals().size()) {
            Royal royal = now.royals().getLast();
            effects.toast(now.name() + " gains " + royal.name() + "  (+" + royal.points() + ")", Theme.seatColor(actor));
        } else if (after.turns() > before.turns() && after.currentPlayer() == actor && !after.isGameOver()) {
            effects.toast(now.name() + " plays again", Theme.seatColor(actor));
        } else if (before.currentPlayer() != after.currentPlayer() && !after.isGameOver() && session.awaitingLocalTurn()
                && localHumans() == 1 && session.seats().get(actor).kind() != SeatKind.LOCAL_HUMAN) {
            effects.toast("Your turn", Theme.seatColor(after.currentPlayer()));
            app.sound(SoundEffect.YOUR_TURN, 0.5);
        }
    }

    private long localHumans() {
        return session.seats().stream().filter(s -> s.kind() == SeatKind.LOCAL_HUMAN).count();
    }

    @Override
    public void message(String from, String text) {
        int seat = -1;
        List<Seat> seats = session.seats();
        for (int i = 0; i < seats.size(); i++) {
            if (seats.get(i).name().equals(from)) {
                seat = i;
            }
        }
        addLog(seat, from.isEmpty() ? text : from + ": " + text);
    }

    @Override
    public void commented(String text) {
        addLog(GameView.COMMENTARY, text);
    }

    /** The log, with Claude in a tab beside it when the game is played at this computer. */
    private Region side() {
        AssistantPanel.Side side = AssistantPanel.attach(app, session, log);
        assistant = side.panel();
        return side.region();
    }

    @Override
    public void turnRejected(String reason) {
        showProblem(reason);
        render(false);
    }

    @Override
    public void seatsChanged(List<Seat> seats) {
        render(false);
    }

    @Override
    public void disconnected(String reason) {
        if (left || finished) {
            return;
        }
        if (rejoin != null) {
            leaveTo(app.askToRejoin(reason) ? rejoin : app::showMenu);
            return;
        }
        Alert alert = new Alert(Alert.AlertType.ERROR, reason, ButtonType.OK);
        alert.initOwner(app.stage());
        alert.setHeaderText("The game was interrupted");
        alert.showAndWait();
        leave();
    }

    // ---------------------------------------------------------------- log and overlays

    private void addLog(int seat, String line) {
        log.getItems().add(new GameView.LogEntry(seat, line));
        log.scrollTo(log.getItems().size() - 1);
    }

    private void showProblem(String message) {
        app.sound(SoundEffect.DENIED);
        effects.toast(message, Color.web("#ff6b6b"));
        table.hint.setText(message);
    }

    private void maybeShowCurtain(DuelState state, boolean myTurn, int viewer) {
        if (!myTurn || localHumans() < 2 || viewer == curtainShownFor || overlay != null) {
            return;
        }
        Label who = new Label(state.player(viewer).name() + "'s turn");
        who.getStyleClass().add("curtain-title");
        Circle avatar = new Circle(26, Theme.seatColor(viewer));
        Label sub = new Label("Pass the screen to " + state.player(viewer).name() + ", then continue.");
        sub.getStyleClass().add("curtain-sub");
        Button ready = new Button("I'm ready");
        ready.getStyleClass().add("primary");
        ready.setDefaultButton(true);
        VBox box = new VBox(14, avatar, who, sub, ready);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("curtain");
        ready.setOnAction(e -> {
            curtainShownFor = viewer;
            closeOverlay();
            render(false);
        });
        showOverlay(box);
        overlay.getStyleClass().add("shade-solid");
        ready.requestFocus();
        app.sound(SoundEffect.YOUR_TURN);
    }

    private void showGameOver(DuelState end) {
        closeOverlay();
        int winner = end.winner();
        DuelPlayer w = end.player(winner);
        Label crown = new Label("♕");
        crown.getStyleClass().add("crown");
        Label title = new Label(w.name() + " wins!");
        title.getStyleClass().add("curtain-title");
        Label how = new Label("Victory by " + DuelRules.victory(w).orElse("the rules"));
        how.getStyleClass().add("curtain-sub");
        VBox standings = new VBox(8);
        for (int seat : List.of(winner, 1 - winner)) {
            DuelPlayer p = end.player(seat);
            Circle dot = new Circle(7, Theme.seatColor(seat));
            Label name = new Label(p.name());
            name.getStyleClass().add(seat == winner ? "standing-winner" : "standing");
            name.setMinWidth(150);
            Label score = new Label(p.points() + " prestige");
            score.getStyleClass().add("standing-score");
            Label detail = new Label(p.crowns() + " crowns · best colour " + p.bestColorPoints() + " · "
                    + p.cards().size() + " cards");
            detail.getStyleClass().add("standing-detail");
            HBox row = new HBox(10, dot, name, score, detail);
            row.setAlignment(Pos.CENTER_LEFT);
            standings.getChildren().add(row);
        }
        Button menu = new Button("Back to menu");
        menu.setOnAction(e -> leave());
        Button view = new Button("View board");
        view.setOnAction(e -> closeOverlay());
        HBox buttons = new HBox(10, view, menu);
        if (rematch != null) {
            Button again = new Button("Play again");
            again.getStyleClass().add("primary");
            again.setOnAction(e -> {
                leave();
                rematch.start();
            });
            buttons.getChildren().add(again);
        }
        buttons.setAlignment(Pos.CENTER);
        VBox box = new VBox(16, crown, title, how, standings, buttons);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("curtain");
        showOverlay(box);
    }

    private void showOverlay(Region content) {
        closeOverlay();
        content.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane shade = new StackPane(content);
        shade.getStyleClass().add("shade");
        overlay = shade;
        root.getChildren().add(root.getChildren().indexOf(effectLayer), shade);
        FadeTransition fade = new FadeTransition(Duration.millis(220), shade);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.play();
        content.setScaleX(0.92);
        content.setScaleY(0.92);
        ScaleTransition pop = new ScaleTransition(Duration.millis(260), content);
        pop.setToX(1);
        pop.setToY(1);
        pop.play();
    }

    private void closeOverlay() {
        if (overlay != null) {
            root.getChildren().remove(overlay);
            overlay = null;
        }
    }

    private void confirmLeave() {
        if (finished) {
            leave();
            return;
        }
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, session instanceof LocalSession<?, ?>
                ? "Leave this game? You can resume it later from the menu."
                : "Leave this game? It cannot be resumed.", ButtonType.YES, ButtonType.NO);
        alert.initOwner(app.stage());
        alert.setHeaderText("Leave game");
        alert.showAndWait().filter(b -> b == ButtonType.YES).ifPresent(b -> leave());
    }

    private static void setClass(Node node, String styleClass, boolean on) {
        if (on && !node.getStyleClass().contains(styleClass)) {
            node.getStyleClass().add(styleClass);
        } else if (!on) {
            node.getStyleClass().remove(styleClass);
        }
    }

    void leave() {
        leaveTo(app::showMenu);
    }

    /** Stops listening, releases the session and goes on to the next screen. */
    private void leaveTo(Runnable next) {
        if (left) {
            return;
        }
        left = true;
        app.settingsProperty().removeListener(settingsListener);
        effects.stop();
        bridge.detach();
        onLeave.run();
        next.run();
    }
}
