package dev.lapidary.assistant;

import dev.lapidary.core.GameState;
import dev.lapidary.duel.DuelState;

/**
 * A game written out for a model: everything on the table, as plain text. It holds only what its
 * viewer may see: face-down cards in other players' hands and the order of the decks stay hidden.
 */
public final class Briefing {

    private Briefing() {
    }

    public static String of(Table table) {
        return switch (table.state()) {
            case GameState classic -> ClassicBriefing.write(classic, table.viewer(), table.seats());
            case DuelState duel -> DuelBriefing.write(duel, table.viewer(), table.seats());
            default -> throw new IllegalArgumentException("Not a game");
        };
    }
}
