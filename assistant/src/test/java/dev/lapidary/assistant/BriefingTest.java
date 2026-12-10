package dev.lapidary.assistant;

import dev.lapidary.ai.AiPlayer;
import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.Expansion;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Reservation;
import dev.lapidary.core.Rules;
import dev.lapidary.core.Turn;
import dev.lapidary.duel.DuelMove;
import dev.lapidary.duel.DuelPlayer;
import dev.lapidary.duel.DuelRules;
import dev.lapidary.duel.DuelState;
import dev.lapidary.duel.Token;
import dev.lapidary.session.GameMode;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BriefingTest {

    private static final List<String> THREE = List.of("you", "the computer (Hard)", "the computer (Easy)");

    /** A classic game in which Bo has reserved a card face-down. */
    private static GameState withBlindReserve() {
        GameState state = GameState.newGame(List.of("Ada", "Bo", "Cy"), 11);
        state = Rules.apply(state, new AiPlayer(Difficulty.NORMAL, 1).chooseTurn(state));
        return Rules.apply(state, Turn.of(new ReserveFromDeck(2, false, 0)));
    }

    @Test
    void theClassicBriefingShowsTheWholeTable() {
        GameState state = withBlindReserve();
        String briefing = Briefing.of(new Table(GameMode.CLASSIC, state, 0, THREE, List.of()));
        assertTrue(briefing.contains("The classic game, 3 players"), briefing);
        assertTrue(briefing.contains("Cy is to play"));
        assertTrue(briefing.contains("Bank: "));
        assertTrue(briefing.contains("Patrons"));
        assertTrue(briefing.contains(state.patrons().getFirst().name()));
        for (int tier = 1; tier <= GameState.TIERS; tier++) {
            assertTrue(briefing.contains(state.display(tier).getFirst().name()), "every card for sale");
        }
        assertTrue(briefing.contains("1. Ada — you"));
        assertTrue(briefing.contains("2. Bo — the computer (Hard)"));
        assertTrue(briefing.matches("(?s).*Bank: \\d+ diamond, \\d+ sapphire, \\d+ emerald, \\d+ ruby, \\d+ onyx, "
                + "\\d+ gold.*"), "every pile, empty ones too");
        assertTrue(briefing.contains("diamond") || briefing.contains("sapphire"), "the game's gem names");
    }

    @Test
    void faceDownCardsStayHiddenFromEveryoneButTheirHolder() {
        GameState state = withBlindReserve();
        Reservation blind = state.player(1).reserved().getFirst();
        assertTrue(blind.blind());
        String name = blind.card().name();

        String forAda = Briefing.of(new Table(GameMode.CLASSIC, state, 0, THREE, List.of()));
        assertFalse(forAda.contains(name), "Ada cannot see Bo's face-down card");
        assertTrue(forAda.contains("a face-down tier II card"), "only that he holds one, from deck II");

        String forEveryone = Briefing.of(new Table(GameMode.CLASSIC, state, Table.EVERYONE, THREE, List.of()));
        assertFalse(forEveryone.contains(name));

        String forBo = Briefing.of(new Table(GameMode.CLASSIC, state, 1, THREE, List.of()));
        assertTrue(forBo.contains(name), "Bo sees his own card");
    }

    @Test
    void everyModuleIsDescribed() {
        GameState state = GameState.newGame(List.of("Ada", "Bo"), 5, EnumSet.allOf(Expansion.class));
        for (int turn = 0; turn < 6; turn++) {
            state = Rules.apply(state, new AiPlayer(Difficulty.NORMAL, turn).chooseTurn(state));
        }
        String briefing = Briefing.of(new Table(GameMode.classic(EnumSet.allOf(Expansion.class)), state, 0,
                List.of("you", "the computer (Normal)"), List.of()));
        assertTrue(briefing.contains("Cities"), briefing);
        assertTrue(briefing.contains("Trading posts"));
        assertTrue(briefing.contains("strongholds not yet placed"));
        assertTrue(briefing.contains("Orient tier") || briefing.contains("Tier I"));
    }

    @Test
    void theDuelBriefingShowsItsBoardAndHidesFaceDownCards() {
        DuelState state = DuelState.newGame(List.of("Ada", "Bo"), 3, true);
        int gold = -1;
        for (int cell = 0; cell < DuelState.CELLS; cell++) {
            if (state.cell(cell) == Token.GOLD) {
                gold = cell;
                break;
            }
        }
        int reserver = state.currentPlayer();
        int other = 1 - reserver;
        state = DuelRules.apply(state, new DuelMove.Reserve(gold, List.of(new DuelMove.Target.Deck(1))));
        DuelPlayer holder = state.player(reserver);
        String name = holder.reserved().getFirst().card().name();
        List<String> seats = List.of("a person here", "a person here");

        String forBo = Briefing.of(new Table(GameMode.duel(true), state, other, seats, List.of()));
        assertTrue(forBo.contains("The duel with the Counterfeiters"), forBo);
        assertTrue(forBo.contains("Token board"));
        assertTrue(forBo.contains("Key: W diamond"), "the board's letters are explained");
        assertTrue(forBo.contains("Royals that can be won"));
        assertTrue(forBo.contains("Counterfeiters for sale"));
        assertTrue(forBo.contains("20 points, 10 crowns"));
        assertFalse(forBo.contains(name), "the other player cannot see the face-down card");
        assertTrue(forBo.contains("a face-down level 1 card"));
        assertTrue(Briefing.of(new Table(GameMode.duel(true), state, reserver, seats, List.of())).contains(name));
    }
}
