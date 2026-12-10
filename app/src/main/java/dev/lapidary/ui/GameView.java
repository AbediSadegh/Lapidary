package dev.lapidary.ui;

import dev.lapidary.core.Action;
import dev.lapidary.core.Action.BuyCard;
import dev.lapidary.core.Action.Purchase;
import dev.lapidary.core.Action.Pass;
import dev.lapidary.core.Action.ReserveCard;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.Action.TakeGems;
import dev.lapidary.core.Card;
import dev.lapidary.core.CardKind;
import dev.lapidary.core.CardLibrary;
import dev.lapidary.core.City;
import dev.lapidary.core.Expansion;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Garrison;
import dev.lapidary.core.Gem;
import dev.lapidary.core.IllegalMoveException;
import dev.lapidary.core.Patron;
import dev.lapidary.core.PlayerState;
import dev.lapidary.core.Purchases;
import dev.lapidary.core.Rules;
import dev.lapidary.core.StrongholdMove;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.TradingPost;
import dev.lapidary.core.Turn;
import dev.lapidary.core.TurnDescriber;
import dev.lapidary.audio.SoundEffect;
import dev.lapidary.profile.Settings;
import dev.lapidary.profile.Settings.TableColor;
import dev.lapidary.session.GameSession;
import dev.lapidary.session.LocalSession;
import dev.lapidary.session.Seat;
import dev.lapidary.session.SeatKind;
import dev.lapidary.session.SessionListener;
import dev.lapidary.ui.TurnEffects.Place;
import dev.lapidary.ui.TurnEffects.Transfer;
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
import javafx.scene.control.ListCell;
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
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The game screen. Every piece of the table is created once and updated in place when the game
 * changes, so nothing jumps around while playing; moves are shown with pieces flying between
 * their places on a separate effect layer.
 */
final class GameView implements SessionListener<GameState, Turn> {

    /** Restarts a finished local game with the same seats, or null when that is not possible. */
    interface Rematch {
        void start();
    }

    /**
     * One line of the game log; {@code seat} is -1 for messages not tied to a player and
     * {@link #COMMENTARY} for the commentator's lines.
     */
    record LogEntry(int seat, String text) {
    }

    /** The log's seat for lines of live commentary. */
    static final int COMMENTARY = -2;

    /** Button clicks this soon after a card's choices open are ignored, so a double click cannot pick one. */
    private static final long ARMING_NANOS = 280_000_000L;
    private static final Duration STAGGER = Duration.millis(70);

    private final LapidaryApp app;
    private final FxSessionBridge<GameState, Turn> bridge;
    private final GameSession<GameState, Turn> session;
    private final Runnable onLeave;
    private final Rematch rematch;
    /** Claude beside the game, when it is played at this computer; null otherwise. */
    private AssistantPanel assistant;
    /** Takes the seat back after the connection to an online game is lost; null for other games. */
    private final Runnable rejoin;

    private final StackPane root = new StackPane();
    private final TableView table;
    private final List<PlayerPanel> panels = new ArrayList<>();
    private final ListView<LogEntry> log = new ListView<>();
    private final TextField chat = new TextField();
    private final Label round = new Label();
    private final Label status = new Label();
    private final Circle statusDot = new Circle(6);
    private final Label finalRound = new Label("Final round");
    private final Pane effectLayer = new Pane();
    private final Effects effects = new Effects(effectLayer);

    private TokenSet selection = TokenSet.EMPTY;
    private CardSlot openSlot;
    private long openedAt;
    private int renderedViewer;
    private int curtainShownFor = -1;
    private boolean finished;
    private boolean left;
    private Node overlay;
    private final ChangeListener<Settings> settingsListener;

    GameView(LapidaryApp app, FxSessionBridge<GameState, Turn> bridge, Runnable onLeave, Rematch rematch,
             Runnable rejoin) {
        this.app = app;
        this.bridge = bridge;
        this.session = bridge.session();
        this.table = new TableView(session.state());
        this.onLeave = onLeave;
        this.rematch = rematch;
        this.rejoin = rejoin;
        build();
        bridge.attach(this);
        GameState start = session.state();
        addLog(-1, start.turnsPlayed() == 0
                ? "The game begins. " + start.player(0).name() + " plays first."
                : "Game resumed in round " + start.round() + ". " + start.player(start.currentPlayer()).name()
                        + " is to play.");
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

    // ---------------------------------------------------------------- building

    private void build() {
        root.getStyleClass().add("game-root");
        GameState state = session.state();
        for (int i = 0; i < state.playerCount(); i++) {
            panels.add(new PlayerPanel(i, state.expansions()));
        }
        wireTable(state);

        log.getStyleClass().add("log");
        log.setFocusTraversable(false);
        log.setCellFactory(list -> new LogCell());
        chat.getStyleClass().add("chat");
        chat.setPromptText("Chat… (Enter to send)");
        chat.setOnAction(e -> {
            String text = chat.getText().strip();
            if (!text.isEmpty()) {
                session.sendChat(text);
                chat.clear();
            }
        });
        boolean networked = session.seats().stream().anyMatch(s -> s.kind() == SeatKind.REMOTE);
        chat.setVisible(networked);

        BorderPane layout = new BorderPane();
        layout.setTop(topBar());
        layout.setCenter(new GameLayout(table.view(), table.width, table.height, panels,
                PlayerPanel.WIDTH, panels.getFirst().panelHeight(), GameLayout.MIN_SIDE, side(), chat));

        effectLayer.setMouseTransparent(true);
        effectLayer.setPickOnBounds(false);
        root.getChildren().addAll(layout, effectLayer);

        // Clicking anywhere outside an open card closes its choices; Escape does too.
        root.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (openSlot != null && !isInside(e.getTarget(), openSlot)) {
                closeCardActions();
            }
        });
        root.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                closeCardActions();
                if (!selection.isEmpty()) {
                    selection = TokenSet.EMPTY;
                    render(false);
                }
            }
        });
    }

    private Region topBar() {
        Label title = new Label("Lapidary");
        title.getStyleClass().add("game-title");
        Set<Expansion> modules = session.state().expansions();
        Label modulesChip = new Label(modules.stream().map(Expansion::displayName).collect(Collectors.joining(" · ")));
        modulesChip.getStyleClass().add("round-chip");
        modulesChip.setVisible(!modules.isEmpty());
        modulesChip.setManaged(!modules.isEmpty());
        HBox gems = new HBox(2);
        gems.setAlignment(Pos.CENTER);
        for (Gem gem : Gem.COLORS) {
            gems.getChildren().add(Theme.gem(gem, 16));
        }
        round.getStyleClass().add("round-chip");
        status.getStyleClass().add("status");
        status.setGraphic(statusDot);
        status.setGraphicTextGap(8);
        finalRound.getStyleClass().add("final-chip");
        finalRound.setVisible(false);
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
        HBox top = new HBox(14, gems, title, modulesChip, round, status, finalRound, grow, SoundToggle.create(app),
                settings, rules, leave);
        top.setAlignment(Pos.CENTER_LEFT);
        top.setPadding(new Insets(8, 16, 8, 16));
        top.setMinHeight(48);
        top.setMaxHeight(48);
        top.getStyleClass().add("top-bar");
        return top;
    }

    private void wireTable(GameState state) {
        for (int i = 0; i < TableView.PATRON_SLOTS; i++) {
            if (table.patrons[i] != null) {
                boolean used = i < state.patrons().size();
                table.patrons[i].setVisible(used);
                table.patrons[i].setManaged(used);
            }
        }
        for (CardSlot slot : table.displaySlots()) {
            slot.setOnMouseClicked(e -> cardClicked(slot, false, e));
        }
        for (int tier = 1; tier <= GameState.TIERS; tier++) {
            int t = tier;
            CardSlot deck = table.decks[tier - 1];
            deck.setOnMouseClicked(e -> deckClicked(deck, t, false, e));
            if (table.orientDecks.length > 0) {
                CardSlot orientDeck = table.orientDecks[tier - 1];
                orientDeck.setOnMouseClicked(e -> deckClicked(orientDeck, t, true, e));
            }
        }
        for (CardSlot slot : table.hand) {
            slot.setOnMouseClicked(e -> cardClicked(slot, true, e));
        }
        for (Gem gem : Gem.values()) {
            TokenView token = table.bank.get(gem);
            token.setOnMouseClicked(e -> bankClicked(gem, e));
        }
        TableView.ActionPanel action = table.action;
        action.take.setOnAction(e -> {
            if (!selection.isEmpty()) {
                perform(new TakeGems(selection));
            }
        });
        action.clear.setOnAction(e -> {
            selection = TokenSet.EMPTY;
            render(false);
        });
        action.pass.setOnAction(e -> perform(new Pass()));
        for (Button b : List.of(action.take, action.clear, action.pass)) {
            b.setFocusTraversable(false);
        }
    }

    // ---------------------------------------------------------------- rendering

    /** Brings every piece in line with the session; {@code animate} flips in newly dealt cards. */
    private void render(boolean animate) {
        GameState state = session.state();
        List<Seat> seats = session.seats();
        boolean myTurn = session.awaitingLocalTurn() && !state.isGameOver();
        int viewer = session.viewerSeat();
        PlayerState me = state.player(viewer);
        boolean viewerIsLocal = seats.get(viewer).kind() == SeatKind.LOCAL_HUMAN;
        renderedViewer = viewer;
        if (!myTurn) {
            closeCardActions();
        }

        renderTopBar(state, seats, myTurn);
        if (state.uses(Expansion.CITIES)) {
            renderCities(state);
        } else {
            renderPatrons(state);
        }
        table.posts.forEach((post, view) -> {
            List<Integer> owners = new ArrayList<>();
            for (int i = 0; i < state.playerCount(); i++) {
                if (state.player(i).has(post)) {
                    owners.add(i);
                }
            }
            view.setOwners(owners);
        });
        int actor = myTurn ? state.currentPlayer() : viewer;
        for (int tier = 1; tier <= GameState.TIERS; tier++) {
            renderDeck(table.decks[tier - 1], tier, false, state.deck(tier).size(), myTurn, me);
            renderRow(table.display[tier - 1], state.display(tier), state, actor, me, myTurn, viewerIsLocal, animate);
            if (table.orientDecks.length > 0) {
                renderDeck(table.orientDecks[tier - 1], tier, true, state.orientDeck(tier).size(), myTurn, me);
                renderRow(table.orientDisplay[tier - 1], state.orientDisplay(tier), state, actor, me, myTurn,
                        viewerIsLocal, animate);
            }
        }
        for (int i = 0; i < table.hand.length; i++) {
            CardSlot slot = table.hand[i];
            Card card = viewerIsLocal && i < me.reserved().size() ? me.reserved().get(i).card() : null;
            slot.show(card, animate);
            slot.setInteractive(myTurn && card != null);
            slot.setAffordable(app.settings().highlightAffordable() && card != null && Rules.canAfford(me, card));
        }
        for (Gem gem : Gem.values()) {
            TokenView token = table.bank.get(gem);
            token.setCount(state.bank().get(gem));
            token.setSelected(selection.get(gem));
            setClass(token, "clickable", myTurn && gem.isColor() && (state.bank().get(gem) > 0 || selection.get(gem) > 0));
        }
        renderActionPanel(state, seats, myTurn);
        for (int i = 0; i < panels.size(); i++) {
            boolean current = i == state.currentPlayer() && !state.isGameOver();
            boolean showHidden = i == viewer && viewerIsLocal;
            panels.get(i).updateModules(state);
            panels.get(i).update(state.player(i), seats.get(i), current, showHidden);
            setClass(panels.get(i), "viewer", i == viewer && viewerIsLocal);
        }
        maybeShowCurtain(state, seats, myTurn, viewer);
    }

    private void renderDeck(CardSlot deck, int tier, boolean orient, int remaining, boolean myTurn, PlayerState me) {
        if (remaining == 0) {
            deck.clear();
        } else {
            deck.showBack(tier, remaining, false, orient);
        }
        deck.setInteractive(myTurn && remaining > 0 && me.reserved().size() < Rules.MAX_RESERVED);
    }

    private void renderRow(CardSlot[] slots, List<Card> shown, GameState state, int actor, PlayerState me,
                           boolean myTurn, boolean viewerIsLocal, boolean animate) {
        for (int i = 0; i < slots.length; i++) {
            CardSlot slot = slots[i];
            Card card = i < shown.size() ? shown.get(i) : null;
            slot.show(card, animate);
            Optional<Garrison> garrison = card == null ? Optional.empty() : state.garrison(card.id());
            slot.setGarrison(garrison.map(g -> Theme.seatColor(g.seat())).orElse(Color.TRANSPARENT),
                    garrison.map(Garrison::count).orElse(0));
            boolean blocked = card != null && Rules.isBlocked(state, actor, card.id());
            slot.setBlocked(blocked);
            slot.setInteractive(myTurn && card != null);
            slot.setAffordable(app.settings().highlightAffordable() && viewerIsLocal && card != null && !blocked
                    && Rules.canAfford(me, card));
        }
    }

    private void renderCities(GameState state) {
        for (CityView view : table.cities) {
            List<Integer> claimants = new ArrayList<>();
            for (int i = 0; i < state.playerCount(); i++) {
                PlayerState p = state.player(i);
                if (view.city().isFulfilledBy(p.points(), p.bonuses())) {
                    claimants.add(i);
                }
            }
            view.setClaimants(claimants);
        }
    }

    private void renderTopBar(GameState state, List<Seat> seats, boolean myTurn) {
        round.setText("Round " + state.round());
        int current = state.currentPlayer();
        String who = state.current().name();
        if (state.isGameOver()) {
            status.setText("Game over");
            statusDot.setFill(Color.web("#e9c25a"));
        } else {
            statusDot.setFill(Theme.seatColor(current));
            if (myTurn) {
                status.setText("Your turn, " + who);
            } else if (seats.get(current).kind() == SeatKind.REMOTE) {
                status.setText("Waiting for " + who + "…");
            } else {
                status.setText(who + " is thinking…");
            }
        }
        finalRound.setVisible(state.isFinalRound() && !state.isGameOver());
    }

    /** Patrons keep their slot for the whole game, so visits leave a gap instead of shifting. */
    private void renderPatrons(GameState state) {
        TableView.PatronSlot[] slots = table.patrons;
        for (TableView.PatronSlot slot : slots) {
            if (slot != null && slot.patron() != null && !state.patrons().contains(slot.patron())) {
                slot.show(null);
            }
        }
        for (Patron patron : state.patrons()) {
            if (table.patronSlotOf(patron.id()) == null) {
                for (TableView.PatronSlot slot : slots) {
                    if (slot.isManaged() && slot.patron() == null) {
                        slot.show(patron);
                        break;
                    }
                }
            }
        }
    }

    private void renderActionPanel(GameState state, List<Seat> seats, boolean myTurn) {
        TableView.ActionPanel panel = table.action;
        int current = state.currentPlayer();
        String who = state.current().name();
        panel.setStyle("-fx-border-color: " + Theme.hex(state.isGameOver()
                ? Color.web("#e9c25a") : Theme.seatColor(current)) + ";");
        panel.showSelection(selection, myTurn);
        if (state.isGameOver()) {
            panel.title.setText("Game over");
            panel.subtitle.setText("Round " + state.round());
            panel.hint.setText("The final scores are in.");
            panel.setButtonsVisible(false, false);
            return;
        }
        String roundText = "round " + state.round() + (state.isFinalRound() ? " (final)" : "");
        panel.subtitle.setText("Round " + state.round() + (state.isFinalRound() ? " · final round" : ""));
        if (!myTurn) {
            panel.title.setText(who);
            panel.subtitle.setText((seats.get(current).kind() == SeatKind.REMOTE ? "to play" : "is thinking…")
                    + " · " + roundText);
            panel.hint.setText(seats.get(current).kind() == SeatKind.AI
                    ? "A computer player is choosing its move."
                    : "Waiting for their move.");
            panel.setButtonsVisible(false, false);
            return;
        }
        panel.title.setText("Your turn");
        boolean mustPass = Rules.legalActions(state).getFirst() instanceof Pass;
        if (mustPass) {
            panel.hint.setText("No move is possible: you must pass.");
            panel.setButtonsVisible(true, true);
            return;
        }
        Optional<String> problem = selection.isEmpty()
                ? Optional.of("Pick 3 different gems, or 2 alike from a pile of 4+. Or click a card.")
                : Rules.checkAction(state, new TakeGems(selection));
        panel.take.setDisable(problem.isPresent());
        panel.clear.setDisable(selection.isEmpty());
        panel.hint.setText(problem.orElse("Take " + selection.describe() + "?"));
        panel.setButtonsVisible(true, false);
    }

    // ---------------------------------------------------------------- input

    private void bankClicked(Gem gem, MouseEvent event) {
        GameState state = session.state();
        if (!session.awaitingLocalTurn() || !gem.isColor()) {
            return;
        }
        closeCardActions();
        if (event.getButton() == MouseButton.SECONDARY) {
            selection = selection.with(gem, Math.max(0, selection.get(gem) - 1));
            render(false);
            return;
        }
        int already = selection.get(gem);
        if (already == 0 && state.bank().get(gem) == 0) {
            return;
        }
        boolean takingTwo = selection.max() == 2;
        if (already == 1 && selection.total() == 1 && state.bank().get(gem) >= Rules.TAKE_TWO_MINIMUM) {
            selection = selection.with(gem, 2);
        } else if (already > 0) {
            selection = selection.with(gem, 0);
        } else if (takingTwo || selection.total() >= Rules.MAX_DIFFERENT_GEMS) {
            selection = TokenSet.of(gem, 1);
        } else {
            selection = selection.with(gem, 1);
        }
        render(false);
        Effects.pulse(table.bank.get(gem).chipNode(), 1.12);
        app.sound(SoundEffect.SELECT);
    }

    private void cardClicked(CardSlot slot, boolean reserved, MouseEvent event) {
        Card card = slot.card();
        if (!session.awaitingLocalTurn() || card == null || event.getButton() != MouseButton.PRIMARY) {
            return;
        }
        if (slot == openSlot) {
            closeCardActions();
            return;
        }
        GameState state = session.state();
        PlayerState me = state.current();
        VBox box = actionBox();
        Optional<Garrison> guard = state.garrison(card.id());
        if (!reserved && Rules.isBlocked(state, state.currentPlayer(), card.id())) {
            Label locked = new Label(state.player(guard.orElseThrow().seat()).name() + "'s strongholds protect this card");
            locked.getStyleClass().add("card-action-warn");
            locked.setWrapText(true);
            box.getChildren().addAll(locked, cancelButton());
            openCardActions(slot, box);
            return;
        }
        if (card.kind() == CardKind.SACRIFICE) {
            boolean can = Rules.canAfford(me, card);
            Button buy = armedButton("Buy", () -> perform(new BuyCard(card.id())));
            buy.getStyleClass().add("primary");
            buy.setDisable(!can);
            Label note = new Label((can ? "discard 2 " : "needs 2 ") + card.sacrificeColor().displayName() + " cards");
            note.getStyleClass().add(can ? "card-action-note" : "card-action-warn");
            note.setWrapText(true);
            box.getChildren().addAll(buy, note);
        } else if (card.kind().needsAssociation() && me.bonuses().total() == 0) {
            Label cannot = new Label("Copies a colour: own a card first");
            cannot.getStyleClass().add("card-action-warn");
            cannot.setWrapText(true);
            box.getChildren().add(cannot);
        } else if (Rules.canAfford(me, card)) {
            List<Integer> fewest = Purchases.fewestGoldCards(me, card);
            TokenSet payment = Rules.payment(me, card, Rules.VIRTUAL_GOLD * fewest.size()).orElseThrow();
            Button buy = armedButton("Buy", () -> perform(new BuyCard(card.id(), Purchase.NONE.withGoldCards(fewest))));
            buy.getStyleClass().add("primary");
            String paysText = payment.isEmpty() ? "free with your bonuses" : "you pay";
            if (!fewest.isEmpty()) {
                paysText += " + " + fewest.size() + " gold card" + (fewest.size() == 1 ? "" : "s");
            }
            Label pays = new Label(paysText);
            pays.getStyleClass().add("card-action-note");
            box.getChildren().addAll(buy, pays);
            if (!payment.isEmpty()) {
                box.getChildren().add(CardView.priceRow(payment, 8.5));
            }
            int most = Purchases.maxUsefulGoldCards(me, card);
            if (most > fewest.size()) {
                List<Integer> all = Rules.goldCards(me, card).stream().limit(most).map(Card::id).toList();
                Button gold = armedButton("Use " + most + " gold card" + (most == 1 ? "" : "s"),
                        () -> perform(new BuyCard(card.id(), Purchase.NONE.withGoldCards(all))));
                box.getChildren().add(gold);
            }
        } else {
            TokenSet missing = card.cost().shortfallAfter(me.bonuses()).shortfallAfter(me.tokens());
            int needed = missing.total() - me.tokens().get(Gem.GOLD);
            Label cannot = new Label("Need " + needed + " more");
            cannot.getStyleClass().add("card-action-warn");
            box.getChildren().addAll(cannot, CardView.priceRow(missing, 8.5));
        }
        if (!reserved) {
            boolean full = me.reserved().size() >= Rules.MAX_RESERVED;
            Button reserve = armedButton(full ? "Hand full" : "Reserve", () -> perform(new ReserveCard(card.id())));
            reserve.setDisable(full);
            box.getChildren().add(reserve);
            if (!full) {
                box.getChildren().add(goldNote(state));
            }
        }
        box.getChildren().add(cancelButton());
        openCardActions(slot, box);
    }

    private void deckClicked(CardSlot slot, int tier, boolean orient, MouseEvent event) {
        GameState state = session.state();
        List<Card> deck = orient ? state.orientDeck(tier) : state.deck(tier);
        if (!session.awaitingLocalTurn() || deck.isEmpty() || event.getButton() != MouseButton.PRIMARY) {
            return;
        }
        if (slot == openSlot) {
            closeCardActions();
            return;
        }
        boolean full = state.current().reserved().size() >= Rules.MAX_RESERVED;
        VBox box = actionBox();
        boolean scouts = state.current().has(TradingPost.SCOUTS) && deck.size() >= 2;
        Label what = new Label((scouts ? "Scouts: draw 2, keep 1 of " : "Top card of ") + (orient ? "Orient " : "")
                + "tier " + TurnDescriber.roman(tier));
        what.getStyleClass().add("card-action-note");
        what.setWrapText(true);
        Button reserve = armedButton(full ? "Hand full" : "Reserve blind",
                () -> perform(new ReserveFromDeck(tier, orient, 0)));
        reserve.getStyleClass().add("primary");
        reserve.setDisable(full);
        box.getChildren().addAll(what, reserve);
        if (!full) {
            box.getChildren().add(goldNote(state));
        }
        box.getChildren().add(cancelButton());
        openCardActions(slot, box);
    }

    private static Label goldNote(GameState state) {
        boolean gold = state.bank().get(Gem.GOLD) > 0;
        Label note = new Label(gold ? "+1 gold" : "no gold left");
        note.getStyleClass().add("card-action-note");
        if (gold) {
            note.setGraphic(TokenView.chip(Gem.GOLD, 14));
        }
        return note;
    }

    private VBox actionBox() {
        VBox box = new VBox(4);
        box.getStyleClass().add("card-actions");
        box.setAlignment(Pos.CENTER);
        box.setPadding(new Insets(6));
        box.setMinSize(CardView.WIDTH, CardView.HEIGHT);
        box.setMaxSize(CardView.WIDTH, CardView.HEIGHT);
        // Clicks on the choices must not reach the card underneath.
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

    private void openCardActions(CardSlot slot, VBox box) {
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

    private static boolean isInside(Object target, Node container) {
        for (Node n = target instanceof Node node ? node : null; n != null; n = n.getParent()) {
            if (n == container) {
                return true;
            }
        }
        return false;
    }

    /** Thrown when the player cancels one of the choices that complete a turn. */
    private static final class Cancelled extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Cancelled() {
            super(null, null, false, false);
        }
    }

    private static <T> T orCancel(Optional<T> choice) {
        return choice.orElseThrow(Cancelled::new);
    }

    /**
     * Completes the action with every decision it needs (Market gem, Scouts card, purchase
     * choices), offers a conquest, then asks for token returns, the patron and the trading post,
     * and submits the turn.
     */
    private void perform(Action action) {
        closeCardActions();
        GameState state = session.state();
        if (!session.awaitingLocalTurn()) {
            return;
        }
        try {
            Action full = complete(state, action);
            GameState acted = Rules.afterAction(state, full);
            BuyCard conquest = null;
            Optional<Card> target = Rules.conquestTarget(acted);
            if (target.isPresent() && TurnDialogs.confirmCard(app.stage(), "Conquest",
                    "All your strongholds stand on " + target.get().name() + ". Buy it now as well?",
                    target.get(), "Conquer it", "Not now")) {
                Card card = target.get();
                conquest = Purchases.complete(acted, card.id(), true,
                        Purchases.fewestGoldCards(acted.current(), card), new DialogChooser(acted));
                acted = Rules.afterConquest(acted, conquest);
            }
            TokenSet discards = TokenSet.EMPTY;
            int excess = Rules.excessTokens(acted);
            if (excess > 0) {
                discards = orCancel(TurnDialogs.chooseDiscards(app.stage(), acted.current().tokens(), excess));
            }
            int patronId = Turn.NO_PATRON;
            List<Patron> eligible = Rules.eligiblePatrons(acted);
            if (eligible.size() > 1) {
                patronId = orCancel(TurnDialogs.choosePatron(app.stage(), eligible)).id();
            }
            TradingPost post = null;
            List<TradingPost> posts = Rules.eligiblePosts(acted);
            if (posts.size() > 1) {
                post = orCancel(TurnDialogs.<TradingPost>chooseOne(app.stage(), "Trading post",
                        "You may open one trading post this turn.", "Open", posts,
                        p -> new PostView(p, 170), p -> ""));
            }
            Turn turn = new Turn(full, conquest, discards, patronId, post);
            Rules.apply(state, turn);
            selection = TokenSet.EMPTY;
            session.submit(turn);
            render(false);
        } catch (Cancelled e) {
            render(false);
        } catch (IllegalMoveException e) {
            showProblem(e.getMessage());
        }
    }

    /** Fills in the decisions an action needs in the expansion modules. */
    private Action complete(GameState state, Action action) {
        PlayerState me = state.current();
        return switch (action) {
            case TakeGems take when me.has(TradingPost.MARKET) && take.gems().max() == 2
                    && take.gems().distinctKinds() == 1 && take.extra() == null -> {
                Gem pair = Gem.COLORS.stream().filter(g -> take.gems().get(g) == 2).findFirst().orElseThrow();
                TokenSet bank = state.bank().minus(take.gems());
                List<Gem> options = Gem.COLORS.stream().filter(g -> g != pair && bank.get(g) > 0).toList();
                if (options.isEmpty() || !bank.isNonNegative()) {
                    yield take;
                }
                Gem extra = options.size() == 1 ? options.getFirst() : orCancel(TurnDialogs.chooseGem(app.stage(),
                        "Market", "Your Market lets you take one more gem of another colour.", options));
                yield new TakeGems(take.gems(), extra);
            }
            case ReserveFromDeck r when me.has(TradingPost.SCOUTS) -> {
                List<Card> deck = r.orient() ? state.orientDeck(r.tier()) : state.deck(r.tier());
                if (deck.size() < 2) {
                    yield r;
                }
                Card kept = orCancel(TurnDialogs.chooseCard(app.stage(), "Scouts",
                        "Your Scouts drew two cards. Keep one; the other goes under the deck.", deck.subList(0, 2)));
                yield new ReserveFromDeck(r.tier(), r.orient(), kept.equals(deck.get(1)) ? 1 : 0);
            }
            case BuyCard buy -> Purchases.complete(state, buy.cardId(), false, buy.purchase().goldCards(),
                    new DialogChooser(state));
            default -> action;
        };
    }

    /** Answers the decisions of a purchase by asking the player. */
    private final class DialogChooser implements Purchases.Chooser {
        private final GameState state;

        DialogChooser(GameState state) {
            this.state = state;
        }

        @Override
        public Gem association(Card card, List<Gem> options) {
            return orCancel(TurnDialogs.chooseGem(app.stage(), card.name(),
                    card.name() + " copies the colour of one of your cards. Which colour?", options));
        }

        @Override
        public List<Integer> sacrifice(Card card, List<List<Integer>> options) {
            return orCancel(TurnDialogs.chooseFromList(app.stage(), card.name(),
                    "Choose the two " + card.sacrificeColor().displayName() + " cards to discard for " + card.name() + ".",
                    "Discard", options, ids -> ids.stream()
                            .map(id -> Purchases.locateOwned(state.current(), id).map(Card::name).orElse("?"))
                            .collect(Collectors.joining(" and "))));
        }

        @Override
        public Card freeCard(Card source, List<Card> options) {
            return orCancel(TurnDialogs.chooseCard(app.stage(), source.name(),
                    source.name() + " lets you take one of these cards for free.", options));
        }

        @Override
        public Gem postGem(List<Gem> options) {
            return orCancel(TurnDialogs.chooseGem(app.stage(), "Counting House",
                    "Your Counting House pays you one gem for the purchase.", options));
        }

        @Override
        public StrongholdMove stronghold(List<StrongholdMove> options) {
            return orCancel(TurnDialogs.chooseFromList(app.stage(), "Strongholds",
                    "After a purchase you place or move one of your strongholds, or remove a lone opposing one.",
                    "Confirm", options, this::describe));
        }

        private String describe(StrongholdMove move) {
            return switch (move) {
                case StrongholdMove.Place(int to) -> "Place a stronghold on " + name(to) + strength(to, 1);
                case StrongholdMove.Move(int from, int to) -> "Move a stronghold from " + name(from) + " to " + name(to)
                        + strength(to, 1);
                case StrongholdMove.Remove(int id) -> "Remove " + state.player(state.garrison(id).orElseThrow().seat()).name()
                        + "'s stronghold from " + name(id);
            };
        }

        private String name(int cardId) {
            return state.displayedCard(cardId).map(c -> c.name() + " (" + (c.isOrient() ? "Orient " : "") + "tier "
                    + TurnDescriber.roman(c.tier()) + ")").orElse("card " + cardId);
        }

        private String strength(int cardId, int added) {
            int now = state.garrison(cardId).filter(g -> g.seat() == state.currentPlayer()).map(Garrison::count).orElse(0);
            return now + added >= Rules.STRONGHOLDS ? "  — all " + Rules.STRONGHOLDS + ": you may conquer it" : "";
        }
    }

    // ---------------------------------------------------------------- session events

    @Override
    public void started(GameState state) {
        render(false);
    }

    @Override
    public void turnPlayed(GameState before, Turn turn, GameState after, List<String> lines) {
        if (left) {
            return;
        }
        int actor = before.currentPlayer();
        lines.forEach(line -> addLog(actor, line));
        if (assistant != null) {
            assistant.afterTurn(actor, after, tip -> addLog(-1, AssistantPanel.TIP + tip));
        }
        selection = TokenSet.EMPTY;

        // Where moving pieces start must be read before the table changes.
        List<Transfer> transfers = TurnEffects.of(before, turn, after);
        List<Bounds> starts = new ArrayList<>();
        for (Transfer t : transfers) {
            starts.add(placeBounds(t.from(), renderedViewer));
        }
        render(true);
        animate(before, after, transfers, starts);
        TurnSounds.classic(before, after, transfers).forEach(cue -> app.sound(cue.effect(), cue.delay()));
        announce(before, after, actor);

        if (after.isGameOver() && !finished) {
            finished = true;
            PauseTransition wait = new PauseTransition(Duration.millis(1100));
            wait.setOnFinished(e -> {
                if (!left) {
                    app.sound(TurnSounds.ending(session.seats(), after.winners()));
                    effects.confetti();
                    showGameOver(after);
                }
            });
            wait.play();
        }
    }

    private void animate(GameState before, GameState after, List<Transfer> transfers, List<Bounds> starts) {
        int viewer = session.viewerSeat();
        Duration delay = Duration.ZERO;
        for (int i = 0; i < transfers.size(); i++) {
            Transfer t = transfers.get(i);
            Bounds from = starts.get(i);
            Bounds to = placeBounds(t.to(), viewer);
            if (from == null || to == null) {
                continue;
            }
            Region ghost = switch (t.piece()) {
                case TOKEN -> TokenView.chip(t.gem(), 40);
                case CARD -> CardView.faceUp(CardLibrary.card(t.id()).orElseThrow());
                case CARD_BACK -> {
                    Card back = CardLibrary.card(t.id()).orElseThrow();
                    yield CardView.faceDown(back.tier(), -1, back.isOrient());
                }
                case PATRON -> new PatronView(patronById(before, t.id()));
            };
            Runnable arrived = arrival(t, after);
            Duration start = t.piece() == TurnEffects.Piece.PATRON ? delay.add(Duration.millis(450)) : delay;
            effects.fly(ghost, from, to, start, arrived);
            delay = delay.add(STAGGER);
        }
    }

    /** What happens when a piece lands: score pops and bonus highlights. */
    private Runnable arrival(Transfer t, GameState after) {
        return switch (t.to()) {
            case Place.Bonus(int seat, Gem gem) -> () -> {
                PlayerPanel panel = panels.get(seat);
                Effects.pulse(panel.bonusNode(gem), 1.3);
                int points = CardLibrary.card(t.id()).map(Card::points).orElse(0);
                if (points > 0) {
                    floatOver(panel.patronsNode(), "+" + points, Color.web("#ffd36b"));
                }
            };
            case Place.Patrons(int seat) -> () -> floatOver(panels.get(seat).patronsNode(),
                    "+" + patronById(after, t.id()).points(), Color.web("#ffe79a"));
            case Place.Tokens(int seat, Gem gem) -> () -> Effects.pulse(panels.get(seat).tokenNode(gem), 1.15);
            default -> null;
        };
    }

    private void floatOver(Node node, String text, Color color) {
        Bounds b = effects.boundsOf(node);
        effects.floatText(text, b.getCenterX(), b.getMinY(), color);
    }

    private static Patron patronById(GameState state, int id) {
        for (Patron p : state.patrons()) {
            if (p.id() == id) {
                return p;
            }
        }
        for (PlayerState player : state.players()) {
            for (Patron p : player.patrons()) {
                if (p.id() == id) {
                    return p;
                }
            }
        }
        throw new IllegalArgumentException("No patron " + id);
    }

    /** The on-screen box of a place on the table, or null when it is not shown. */
    private Bounds placeBounds(Place place, int viewer) {
        Node node = switch (place) {
            case Place.Bank(Gem gem) -> table.bank.get(gem).chipNode();
            case Place.Tokens(int seat, Gem gem) -> panels.get(seat).tokenNode(gem);
            case Place.Bonus(int seat, Gem gem) -> panels.get(seat).bonusNode(gem);
            case Place.Reserved(int seat, int index) -> seat == viewer && session.seats().get(seat).kind() == SeatKind.LOCAL_HUMAN
                    ? table.hand[Math.min(index, table.hand.length - 1)]
                    : panels.get(seat).reserveNode(index);
            case Place.Display(int cardId) -> {
                CardSlot slot = table.slotOf(cardId);
                yield slot == null ? null : slot;
            }
            case Place.Deck(int tier, boolean orient) -> orient ? table.orientDecks[tier - 1] : table.decks[tier - 1];
            case Place.PatronTile(int patronId) -> {
                TableView.PatronSlot slot = table.patronSlotOf(patronId);
                yield slot == null ? null : slot;
            }
            case Place.Patrons(int seat) -> panels.get(seat).patronsNode();
        };
        return node == null || node.getScene() == null ? null : effects.boundsOf(node);
    }

    /** Short banners for the moments worth noticing. */
    private void announce(GameState before, GameState after, int actor) {
        PlayerState was = before.player(actor);
        PlayerState now = after.player(actor);
        if (now.patrons().size() > was.patrons().size()) {
            Patron patron = now.patrons().getLast();
            effects.toast(patron.name() + " visits " + now.name() + "  (+" + patron.points() + ")", Theme.seatColor(actor));
        } else if (now.posts().size() > was.posts().size()) {
            TradingPost post = now.posts().stream().filter(p -> !was.has(p)).findFirst().orElseThrow();
            effects.toast(now.name() + " opens the " + post.displayName(), Theme.seatColor(actor));
        } else if (!before.isFinalRound() && after.isFinalRound() && !after.isGameOver()) {
            effects.toast(after.uses(Expansion.CITIES)
                    ? now.name() + " claims a city: final round!"
                    : now.name() + " reached " + now.points() + " prestige: final round!", Color.web("#ff8a65"));
        } else if (!after.isGameOver() && session.awaitingLocalTurn() && localHumans() == 1
                && session.seats().get(actor).kind() != SeatKind.LOCAL_HUMAN) {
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
        addLog(COMMENTARY, text);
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
        log.getItems().add(new LogEntry(seat, line));
        log.scrollTo(log.getItems().size() - 1);
    }

    /** Log lines with a dot in the colour of the player they are about. */
    static final class LogCell extends ListCell<LogEntry> {
        private final Circle dot = new Circle(4);

        LogCell() {
            setGraphicTextGap(8);
            setWrapText(true);
            setPrefWidth(0);
        }

        @Override
        protected void updateItem(LogEntry item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setText(null);
                setGraphic(null);
                return;
            }
            boolean commentary = item.seat() == COMMENTARY;
            setText(commentary ? "Commentator: " + item.text() : item.text());
            dot.setFill(commentary ? Color.web("#f0c766")
                    : item.seat() < 0 ? Color.web("#8f7f70") : Theme.seatColor(item.seat()));
            setGraphic(dot);
            getStyleClass().remove("log-commentary");
            if (commentary) {
                getStyleClass().add("log-commentary");
            }
        }
    }

    private void showProblem(String message) {
        app.sound(SoundEffect.DENIED);
        effects.toast(message, Color.web("#ff6b6b"));
        table.action.hint.setText(message);
    }

    private void maybeShowCurtain(GameState state, List<Seat> seats, boolean myTurn, int viewer) {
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
        });
        showOverlay(box);
        overlay.getStyleClass().add("shade-solid");
        ready.requestFocus();
        app.sound(SoundEffect.YOUR_TURN);
    }

    private void showGameOver(GameState end) {
        closeOverlay();
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < end.playerCount(); i++) {
            order.add(i);
        }
        order.sort(Comparator.<Integer>comparingInt(i -> -end.player(i).points())
                .thenComparingInt(i -> end.player(i).purchased().size()));
        List<Integer> winners = end.winners();
        Label crown = new Label("♕");
        crown.getStyleClass().add("crown");
        Label title = new Label(winners.size() == 1
                ? end.player(winners.getFirst()).name() + " wins!"
                : "Shared victory!");
        title.getStyleClass().add("curtain-title");
        VBox standings = new VBox(8);
        standings.setAlignment(Pos.CENTER_LEFT);
        int place = 1;
        for (int seat : order) {
            PlayerState p = end.player(seat);
            Label rank = new Label(place++ + ".");
            rank.getStyleClass().add("standing-rank");
            Circle dot = new Circle(7, Theme.seatColor(seat));
            Label name = new Label(p.name());
            name.getStyleClass().add(winners.contains(seat) ? "standing-winner" : "standing");
            name.setMinWidth(150);
            Label score = new Label(p.points() + " prestige");
            score.getStyleClass().add("standing-score");
            Label detail = new Label(p.purchased().size() + " cards · " + p.patrons().size()
                    + (p.patrons().size() == 1 ? " patron" : " patrons"));
            detail.getStyleClass().add("standing-detail");
            HBox row = new HBox(10, rank, dot, name, score, detail);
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
        VBox box = new VBox(16, crown, title, standings, buttons);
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

    /** Stops listening, releases the session and returns to the menu. */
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
        panels.forEach(PlayerPanel::dispose);
        bridge.detach();
        onLeave.run();
        next.run();
    }
}
