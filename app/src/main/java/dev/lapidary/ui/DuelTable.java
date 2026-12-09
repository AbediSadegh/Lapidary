package dev.lapidary.ui;

import dev.lapidary.duel.DuelDescriber;
import dev.lapidary.duel.DuelState;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Polygon;

import java.util.ArrayList;
import java.util.List;

/**
 * The duel table: royals, the 5×5 board, the privileges still on the table, the bag, the
 * three-level pyramid of cards with its decks, the counterfeiters' market (when used) and the
 * action panel. Fixed size; the window only scales it.
 */
final class DuelTable {

    static final double PAD = 16;
    static final double GAP = 12;
    static final double CELL = 64;
    static final double CELL_GAP = 8;
    static final double BOARD = 5 * CELL + 4 * CELL_GAP + 2 * 12;
    static final double LEFT = 4 * DuelCardView.ROYAL_WIDTH + 3 * 8;
    static final double RIGHT = 6 * DuelCardView.WIDTH + 5 * GAP;
    static final double PYRAMID = 3 * DuelCardView.HEIGHT + 2 * GAP;
    static final double INFO = 40;
    static final double ACTION = 124;

    final double width;
    final double height;

    final List<DuelSlot> royals = new ArrayList<>();
    final List<BoardCell> cells = new ArrayList<>();
    final HBox tablePrivileges = new HBox(6);
    final Label bag = new Label();
    final Node bagNode;
    /** Pyramid slots by level (index 0 is level I). */
    final List<List<DuelSlot>> pyramid = new ArrayList<>();
    final DuelSlot[] decks = new DuelSlot[3];
    final List<DuelSlot> market = new ArrayList<>();
    final DuelSlot marketDeck;
    final Label title = new Label();
    final Label hint = new Label();
    final HBox buttons = new HBox(8);
    private final HBox root;

    DuelTable(boolean counterfeiters) {
        // Left column: royals, board, table privileges and bag.
        HBox royalRow = new HBox(8);
        fix(royalRow, LEFT, DuelCardView.ROYAL_HEIGHT);
        for (int i = 0; i < DuelState.ROYALS_SHOWN; i++) {
            DuelSlot slot = new DuelSlot(DuelCardView.ROYAL_WIDTH, DuelCardView.ROYAL_HEIGHT, 1, "Royal");
            royals.add(slot);
            royalRow.getChildren().add(slot);
        }

        GridPane grid = new GridPane();
        grid.setHgap(CELL_GAP);
        grid.setVgap(CELL_GAP);
        for (int i = 0; i < DuelState.CELLS; i++) {
            BoardCell cell = new BoardCell(i, CELL);
            cells.add(cell);
            grid.add(cell, i % DuelState.SIZE, i / DuelState.SIZE);
        }
        StackPane board = new StackPane(grid);
        board.getStyleClass().add("duel-board");
        board.setPadding(new Insets(12));
        fix(board, BOARD, BOARD);
        StackPane boardBox = new StackPane(board);
        fix(boardBox, LEFT, BOARD);

        Label privilegeLabel = new Label("Privileges");
        privilegeLabel.getStyleClass().add("row-label");
        tablePrivileges.setAlignment(Pos.CENTER_LEFT);
        tablePrivileges.setMinWidth(3 * 30 + 12);
        Region grow = new Region();
        HBox.setHgrow(grow, Priority.ALWAYS);
        Pane bagIcon = bagIcon();
        bag.getStyleClass().add("row-label");
        bag.setGraphic(bagIcon);
        bagNode = bagIcon;
        HBox info = new HBox(10, privilegeLabel, tablePrivileges, grow, bag);
        info.setAlignment(Pos.CENTER_LEFT);
        info.getStyleClass().add("duel-info");
        info.setPadding(new Insets(0, 12, 0, 12));
        fix(info, LEFT, INFO);

        VBox left = new VBox(GAP, royalRow, boardBox, info);
        double leftHeight = DuelCardView.ROYAL_HEIGHT + BOARD + INFO + 2 * GAP;
        fix(left, LEFT, leftHeight);

        // Right column: the pyramid, then the action panel.
        VBox rows = new VBox(GAP);
        for (int level = 1; level <= 3; level++) {
            pyramid.add(new ArrayList<>());
        }
        for (int level = 3; level >= 1; level--) {
            decks[level - 1] = new DuelSlot(DuelCardView.WIDTH, DuelCardView.HEIGHT, 1, "Deck empty");
            HBox cards = new HBox(GAP);
            cards.setAlignment(Pos.CENTER);
            int count = DuelState.PYRAMID.get(level - 1);
            for (int i = 0; i < count; i++) {
                DuelSlot slot = new DuelSlot(DuelCardView.WIDTH, DuelCardView.HEIGHT, 1, null);
                pyramid.get(level - 1).add(slot);
                cards.getChildren().add(slot);
            }
            fix(cards, RIGHT - DuelCardView.WIDTH - GAP, DuelCardView.HEIGHT);
            HBox row = new HBox(GAP, decks[level - 1], cards);
            fix(row, RIGHT, DuelCardView.HEIGHT);
            rows.getChildren().add(row);
        }
        fix(rows, RIGHT, PYRAMID);

        title.getStyleClass().add("action-title");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        hint.setMaxWidth(RIGHT - 28);
        hint.setPrefWidth(RIGHT - 28);
        hint.setMinHeight(Region.USE_PREF_SIZE);
        buttons.setAlignment(Pos.CENTER_LEFT);
        VBox action = new VBox(4, title, hint, buttons);
        action.getStyleClass().add("action-panel");
        action.setPadding(new Insets(10, 14, 10, 14));
        double actionHeight = leftHeight - PYRAMID - GAP;
        fix(action, RIGHT, actionHeight);

        VBox right = new VBox(GAP, rows, action);
        fix(right, RIGHT, leftHeight);

        HBox top = new HBox(24, left, right);
        double contentWidth = LEFT + 24 + RIGHT;
        double contentHeight = leftHeight;
        VBox content = new VBox(18, top);

        if (counterfeiters) {
            Label label = new Label("Counterfeiters");
            label.getStyleClass().add("row-label");
            label.setRotate(-90);
            StackPane labelBox = new StackPane(new Group(label));
            fix(labelBox, 30, DuelCardView.HEIGHT);
            marketDeck = new DuelSlot(DuelCardView.WIDTH, DuelCardView.HEIGHT, 1, "No more counterfeiters");
            HBox row = new HBox(GAP, labelBox, marketDeck);
            for (int i = 0; i < DuelState.MARKET_SIZE; i++) {
                DuelSlot slot = new DuelSlot(DuelCardView.WIDTH, DuelCardView.HEIGHT, 1, null);
                market.add(slot);
                row.getChildren().add(slot);
            }
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("duel-market");
            row.setPadding(new Insets(8, 12, 8, 8));
            fix(row, contentWidth, DuelCardView.HEIGHT + 16);
            content.getChildren().add(row);
            contentHeight += 18 + DuelCardView.HEIGHT + 16;
        } else {
            marketDeck = null;
        }
        fix(content, contentWidth, contentHeight);

        width = contentWidth + 2 * PAD;
        height = contentHeight + 2 * PAD;
        root = new HBox(content);
        root.setPadding(new Insets(PAD));
        root.getStyleClass().addAll("table", "duel-table");
        fix(root, width, height);
    }

    Region view() {
        return root;
    }

    /** Every jewel card slot of the pyramid. */
    List<DuelSlot> pyramidSlots() {
        List<DuelSlot> all = new ArrayList<>();
        pyramid.forEach(all::addAll);
        return all;
    }

    /** The pyramid slot showing a card, or null. */
    DuelSlot slotOf(String key) {
        for (DuelSlot slot : pyramidSlots()) {
            if (key.equals(slot.key())) {
                return slot;
            }
        }
        for (DuelSlot slot : market) {
            if (key.equals(slot.key())) {
                return slot;
            }
        }
        for (DuelSlot slot : royals) {
            if (key.equals(slot.key())) {
                return slot;
            }
        }
        return null;
    }

    static String deckLabel(int level) {
        return "Deck " + DuelDescriber.roman(level);
    }

    Button addButton(String text, boolean primary, Runnable action) {
        Button button = new Button(text);
        button.setFocusTraversable(false);
        if (primary) {
            button.getStyleClass().add("primary");
        }
        button.setOnAction(e -> action.run());
        buttons.getChildren().add(button);
        return button;
    }

    private static Pane bagIcon() {
        Ellipse sack = new Ellipse(14, 19, 12, 11);
        sack.setFill(Color.web("#8a5a2b"));
        sack.setStroke(Color.web("#3b2410"));
        Polygon neck = new Polygon(8, 4, 20, 4, 16, 10, 12, 10);
        neck.setFill(Color.web("#a8743c"));
        neck.setStroke(Color.web("#3b2410"));
        Pane icon = new Pane(sack, neck);
        icon.setMinSize(28, 30);
        icon.setMaxSize(28, 30);
        return icon;
    }

    private static void fix(Region region, double w, double h) {
        region.setMinSize(w, h);
        region.setPrefSize(w, h);
        region.setMaxSize(w, h);
    }
}
