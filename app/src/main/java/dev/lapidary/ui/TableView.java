package dev.lapidary.ui;

import dev.lapidary.core.City;
import dev.lapidary.core.Expansion;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Gem;
import dev.lapidary.core.Patron;
import dev.lapidary.core.Rules;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.TradingPost;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The table: patrons or cities, three tiers of decks and cards (with the Orient cards beside
 * them when that module is used), the trading posts, the viewer's reserve with the action panel,
 * and the bank. Every region has a fixed size that depends only on the modules in play, so the
 * table never changes size during a game; the window only ever scales it as a whole.
 */
final class TableView {

    static final double GAP = 12;
    static final double ORIENT_GAP = 22;
    static final double POST_GAP = 8;
    static final double BASE_BOARD_WIDTH = 5 * CardView.WIDTH + 4 * GAP;
    static final double BANK_WIDTH = 108;
    static final double TOKEN_SIZE = 64;
    static final double PADDING = 16;
    static final int PATRON_SLOTS = 5;

    final double boardWidth;
    final double boardHeight;
    final double width;
    final double height;

    final PatronSlot[] patrons = new PatronSlot[PATRON_SLOTS];
    final List<CityView> cities = new ArrayList<>();
    final Map<TradingPost, PostView> posts = new EnumMap<>(TradingPost.class);
    /** Display slots by tier (index 0 is tier I) and position. */
    final CardSlot[][] display = new CardSlot[3][GameState.DISPLAY_SLOTS];
    final CardSlot[] decks = new CardSlot[3];
    /** Orient display slots and decks by tier; empty arrays without the Orient module. */
    final CardSlot[][] orientDisplay;
    final CardSlot[] orientDecks;
    final CardSlot[] hand = new CardSlot[Rules.MAX_RESERVED];
    final Map<Gem, TokenView> bank = new EnumMap<>(Gem.class);
    final ActionPanel action;
    private final HBox root;

    TableView(GameState state) {
        boolean orient = state.uses(Expansion.ORIENT);
        boardWidth = BASE_BOARD_WIDTH + (orient ? ORIENT_GAP + 3 * CardView.WIDTH + 2 * GAP : 0);
        orientDisplay = new CardSlot[orient ? 3 : 0][GameState.ORIENT_SLOTS];
        orientDecks = new CardSlot[orient ? 3 : 0];
        action = new ActionPanel(boardWidth - 3 * CardView.WIDTH - 3 * GAP);

        VBox board = new VBox(GAP);
        double rowsHeight = 0;
        if (state.uses(Expansion.TRADING_POSTS)) {
            HBox postRow = new HBox(POST_GAP);
            fix(postRow, boardWidth, PostView.HEIGHT);
            double postWidth = (boardWidth - (TradingPost.values().length - 1) * POST_GAP) / TradingPost.values().length;
            for (TradingPost post : TradingPost.values()) {
                PostView view = new PostView(post, postWidth);
                posts.put(post, view);
                postRow.getChildren().add(view);
            }
            board.getChildren().add(postRow);
            rowsHeight += PostView.HEIGHT + GAP;
        }

        HBox topRow = new HBox(GAP);
        topRow.setAlignment(Pos.CENTER);
        fix(topRow, boardWidth, PatronView.SIZE);
        if (state.uses(Expansion.CITIES)) {
            double cityWidth = (boardWidth - (GameState.CITIES_IN_PLAY - 1) * GAP) / GameState.CITIES_IN_PLAY;
            for (City city : state.cities()) {
                CityView view = new CityView(city, cityWidth);
                cities.add(view);
                topRow.getChildren().add(view);
            }
        } else {
            for (int i = 0; i < PATRON_SLOTS; i++) {
                patrons[i] = new PatronSlot();
                topRow.getChildren().add(patrons[i]);
            }
        }
        board.getChildren().add(topRow);
        rowsHeight += PatronView.SIZE + GAP;

        for (int tier = 3; tier >= 1; tier--) {
            HBox row = new HBox(GAP);
            fix(row, boardWidth, CardView.HEIGHT);
            decks[tier - 1] = new CardSlot("Deck empty");
            row.getChildren().add(decks[tier - 1]);
            for (int i = 0; i < GameState.DISPLAY_SLOTS; i++) {
                display[tier - 1][i] = new CardSlot(null);
                row.getChildren().add(display[tier - 1][i]);
            }
            if (orient) {
                Region divider = new Region();
                divider.getStyleClass().add("orient-divider");
                fix(divider, ORIENT_GAP - GAP, CardView.HEIGHT);
                orientDecks[tier - 1] = new CardSlot("Orient deck empty");
                orientDecks[tier - 1].getStyleClass().add("orient-slot");
                row.getChildren().addAll(divider, orientDecks[tier - 1]);
                for (int i = 0; i < GameState.ORIENT_SLOTS; i++) {
                    orientDisplay[tier - 1][i] = new CardSlot(null);
                    orientDisplay[tier - 1][i].getStyleClass().add("orient-slot");
                    row.getChildren().add(orientDisplay[tier - 1][i]);
                }
            }
            board.getChildren().add(row);
            rowsHeight += CardView.HEIGHT + GAP;
        }
        HBox handRow = new HBox(GAP);
        fix(handRow, boardWidth, CardView.HEIGHT);
        for (int i = 0; i < hand.length; i++) {
            hand[i] = new CardSlot("Reserve\nslot");
            hand[i].getStyleClass().add("hand-slot");
            handRow.getChildren().add(hand[i]);
        }
        handRow.getChildren().add(action);
        board.getChildren().add(handRow);
        boardHeight = rowsHeight + CardView.HEIGHT;
        fix(board, boardWidth, boardHeight);

        VBox bankColumn = new VBox(12);
        bankColumn.getStyleClass().add("bank");
        bankColumn.setAlignment(Pos.CENTER);
        Label bankLabel = new Label("Bank");
        bankLabel.getStyleClass().add("row-label");
        bankColumn.getChildren().add(bankLabel);
        for (Gem gem : Gem.values()) {
            TokenView token = new TokenView(gem, 0, TOKEN_SIZE, true);
            bank.put(gem, token);
            bankColumn.getChildren().add(token);
        }
        fix(bankColumn, BANK_WIDTH, boardHeight);

        width = boardWidth + 18 + BANK_WIDTH + 2 * PADDING;
        height = boardHeight + 2 * PADDING;
        root = new HBox(18, board, bankColumn);
        root.setPadding(new Insets(PADDING));
        root.getStyleClass().add("table");
        fix(root, width, height);
    }

    Region view() {
        return root;
    }

    /** The display slot, base or Orient, currently holding a card, or null. */
    CardSlot slotOf(int cardId) {
        for (CardSlot[][] rows : List.of(display, orientDisplay)) {
            for (CardSlot[] row : rows) {
                for (CardSlot slot : row) {
                    if (slot.card() != null && slot.card().id() == cardId) {
                        return slot;
                    }
                }
            }
        }
        return null;
    }

    /** Every face-up display slot, base and Orient. */
    List<CardSlot> displaySlots() {
        List<CardSlot> all = new ArrayList<>();
        for (CardSlot[][] rows : List.of(display, orientDisplay)) {
            for (CardSlot[] row : rows) {
                all.addAll(List.of(row));
            }
        }
        return all;
    }

    PatronSlot patronSlotOf(int patronId) {
        for (PatronSlot slot : patrons) {
            if (slot != null && slot.patron() != null && slot.patron().id() == patronId) {
                return slot;
            }
        }
        return null;
    }

    List<CardSlot> allCardSlots() {
        List<CardSlot> all = displaySlots();
        all.addAll(List.of(decks));
        all.addAll(List.of(orientDecks));
        all.addAll(List.of(hand));
        return all;
    }

    static void fix(Region region, double width, double height) {
        region.setMinSize(width, height);
        region.setPrefSize(width, height);
        region.setMaxSize(width, height);
    }

    /** A fixed place for a patron tile. */
    static final class PatronSlot extends StackPane {
        private final Region placeholder = new Region();
        private PatronView view;

        PatronSlot() {
            getStyleClass().add("patron-slot");
            fix(this, PatronView.SIZE, PatronView.SIZE);
            placeholder.getStyleClass().add("patron-placeholder");
            getChildren().add(placeholder);
        }

        Patron patron() {
            return view == null ? null : view.patron();
        }

        Node face() {
            return view != null ? view : placeholder;
        }

        void show(Patron patron) {
            if (patron == null) {
                if (view != null) {
                    getChildren().remove(view);
                    view = null;
                }
                placeholder.setVisible(true);
            } else if (view == null || !view.patron().equals(patron)) {
                if (view != null) {
                    getChildren().remove(view);
                }
                view = new PatronView(patron);
                placeholder.setVisible(false);
                getChildren().add(view);
            }
        }
    }

    /** Whose turn it is, the gems picked so far, guidance, and the buttons to act. */
    static final class ActionPanel extends VBox {
        final Label title = new Label();
        final Label subtitle = new Label();
        final HBox selection = new HBox(4);
        final Label hint = new Label();
        final Button take = new Button("Take gems");
        final Button clear = new Button("Clear");
        final Button pass = new Button("Pass");
        private final HBox buttons;

        ActionPanel(double width) {
            super(3);
            getStyleClass().add("action-panel");
            setPadding(new Insets(8, 10, 8, 10));
            fix(this, width, CardView.HEIGHT);
            title.getStyleClass().add("action-title");
            title.setMinHeight(22);
            title.setMaxHeight(22);
            subtitle.getStyleClass().add("action-sub");
            subtitle.setMinHeight(16);
            subtitle.setMaxHeight(16);
            selection.setAlignment(Pos.CENTER_LEFT);
            selection.setMinHeight(28);
            selection.setMaxHeight(28);
            hint.getStyleClass().add("hint");
            hint.setWrapText(true);
            hint.setMinHeight(34);
            hint.setMaxHeight(34);
            hint.setMaxWidth(width - 20);
            hint.setAlignment(Pos.TOP_LEFT);
            take.getStyleClass().add("primary");
            pass.setVisible(false);
            pass.setManaged(false);
            buttons = new HBox(6, take, clear, pass);
            buttons.setAlignment(Pos.CENTER_LEFT);
            buttons.setMinHeight(30);
            buttons.setMaxHeight(30);
            getChildren().addAll(title, subtitle, selection, hint, buttons);
        }

        /** Shows the picked gems as chips, or a placeholder line. */
        void showSelection(TokenSet picked, boolean active) {
            selection.getChildren().clear();
            if (picked.isEmpty()) {
                Label none = new Label(active ? "No gems picked" : "");
                none.getStyleClass().add("action-sub");
                selection.getChildren().add(none);
                return;
            }
            for (Gem gem : Gem.values()) {
                for (int i = 0; i < picked.get(gem); i++) {
                    selection.getChildren().add(TokenView.chip(gem, 26));
                }
            }
        }

        /** Shows or hides the buttons without changing the panel's layout. */
        void setButtonsVisible(boolean visible, boolean mustPass) {
            buttons.setVisible(visible);
            take.setVisible(!mustPass);
            take.setManaged(!mustPass);
            clear.setVisible(!mustPass);
            clear.setManaged(!mustPass);
            pass.setVisible(mustPass);
            pass.setManaged(mustPass);
        }
    }
}
