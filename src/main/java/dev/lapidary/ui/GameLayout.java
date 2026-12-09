package dev.lapidary.ui;

import javafx.scene.layout.Region;
import javafx.scene.transform.Scale;

import java.util.List;

/**
 * Arranges the game screen for any window size. The table and the player panels have fixed
 * natural sizes and are only ever scaled as a whole, so nothing inside them reflows; the log and
 * chat take whatever room is left.
 *
 * <p>Positions are computed from the fixed natural sizes, never from the children's current
 * bounds, so hover glows, animations or effects cannot nudge anything.
 */
final class GameLayout extends Region {

    static final double PAD = 12;
    private static final double MAX_TABLE_SCALE = 1.6;
    private static final double MAX_PLAYER_SCALE = 1.35;
    private static final double MIN_PLAYER_SCALE = 0.55;
    /** The narrowest side column the table leaves, unless a layout asks for more. */
    static final double MIN_SIDE = 300;
    private static final double MIN_LOG = 96;
    private static final double PLAYER_GAP = 8;

    private final Region table;
    private final double tw;
    private final double th;
    private final List<? extends Region> players;
    private final double panelWidth;
    private final double panelHeight;
    private final double minSide;
    private final Region log;
    private final Region chat;
    private final Scale tableScale = new Scale(1, 1, 0, 0);
    private final Scale playerScale = new Scale(1, 1, 0, 0);

    /**
     * @param players panels of one fixed size, {@code panelWidth} by {@code panelHeight}
     * @param minSide the width kept beside the table for the panels before the table shrinks
     */
    GameLayout(Region table, double tableWidth, double tableHeight, List<? extends Region> players,
               double panelWidth, double panelHeight, double minSide, Region log, Region chat) {
        this.table = table;
        this.tw = tableWidth;
        this.th = tableHeight;
        this.players = List.copyOf(players);
        this.panelWidth = panelWidth;
        this.panelHeight = panelHeight;
        this.minSide = Math.max(MIN_SIDE, minSide);
        this.log = log;
        this.chat = chat;
        table.setManaged(false);
        table.getTransforms().add(tableScale);
        getChildren().add(table);
        for (Region panel : this.players) {
            panel.setManaged(false);
            panel.getTransforms().add(playerScale);
            getChildren().add(panel);
        }
        getChildren().addAll(log, chat);
    }

    @Override
    protected void layoutChildren() {
        double width = getWidth();
        double height = getHeight();
        double availableHeight = Math.max(100, height - 2 * PAD);

        double scale = Math.min(MAX_TABLE_SCALE, Math.min(availableHeight / th, (width - minSide - 3 * PAD) / tw));
        scale = Math.max(0.3, scale);
        double tableWidth = tw * scale;

        double sideWidth = Math.max(MIN_SIDE * 0.6, width - tableWidth - 3 * PAD);
        double chatHeight = chat.isVisible() ? chat.prefHeight(sideWidth) : 0;

        // Player panels: one column, or two when there is plenty of room beside the table.
        int count = players.size();
        int columns = count > 2 && sideWidth >= 2 * panelWidth * 0.95 + PLAYER_GAP ? 2 : 1;
        int rows = (count + columns - 1) / columns;
        double gridWidth = columns * panelWidth + (columns - 1) * PLAYER_GAP;
        double gridHeight = rows * panelHeight + (rows - 1) * PLAYER_GAP;
        double roomForPlayers = availableHeight - MIN_LOG - chatHeight - 2 * PAD;
        double ps = Math.min(MAX_PLAYER_SCALE, Math.min(sideWidth / gridWidth, roomForPlayers / gridHeight));
        ps = Math.max(MIN_PLAYER_SCALE, ps);

        // Do not stretch the side column far beyond what the panels use; centre the whole
        // composition instead.
        double usedSide = Math.max(Math.min(sideWidth, Math.max(gridWidth * ps, 420)), MIN_SIDE * 0.6);
        double total = tableWidth + PAD + usedSide;
        double left = Math.max(PAD, (width - total) / 2);

        tableScale.setX(scale);
        tableScale.setY(scale);
        table.resize(tw, th);
        table.relocate(left, PAD + (availableHeight - th * scale) / 2);

        double sideX = left + tableWidth + PAD;
        playerScale.setX(ps);
        playerScale.setY(ps);
        double gridX = sideX + (usedSide - gridWidth * ps) / 2;
        for (int i = 0; i < count; i++) {
            Region panel = players.get(i);
            int row = i / columns;
            int column = i % columns;
            panel.resize(panelWidth, panelHeight);
            panel.relocate(gridX + column * (panelWidth + PLAYER_GAP) * ps,
                    PAD + row * (panelHeight + PLAYER_GAP) * ps);
        }
        double logY = PAD + gridHeight * ps + PAD;
        double logHeight = Math.max(MIN_LOG * 0.5, height - PAD - chatHeight - PAD / 2 - logY);
        log.resizeRelocate(sideX, logY, usedSide, logHeight);
        chat.resizeRelocate(sideX, logY + logHeight + PAD / 2, usedSide, chatHeight);
    }

    @Override
    protected double computePrefWidth(double height) {
        return tw + panelWidth + 3 * PAD;
    }

    @Override
    protected double computePrefHeight(double width) {
        return th + 2 * PAD;
    }

    @Override
    protected double computeMinWidth(double height) {
        return 400;
    }

    @Override
    protected double computeMinHeight(double width) {
        return 300;
    }
}
