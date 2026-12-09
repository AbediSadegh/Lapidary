package dev.lapidary.duel;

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
import dev.lapidary.duel.DuelMove.TakeTokens;
import dev.lapidary.duel.DuelMove.Target;
import dev.lapidary.duel.DuelMove.UsePrivileges;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DuelCodecTest {

    @Test
    void everyMoveRoundTrips() {
        List<DuelMove> moves = List.of(
                new UsePrivileges(2, List.of(3, 17, 4)),
                new Replenish(),
                new TakeTokens(List.of(0, 6, 12)),
                new Reserve(9, List.of(new Target.PyramidCard(14))),
                new Reserve(9, List.of(new Target.Deck(3), new Target.PyramidCard(60))),
                new Buy(51, Tokens.of(2, 2, 0, 0, 0, 1, 1), Token.RED),
                new Buy(4, Tokens.EMPTY, null),
                new BuyCounterfeiter(7, Tokens.of(0, 0, 0, 1, 2, 0, 0, 2)),
                new Pass(),
                new PickCells(List.of()),
                new PickCells(List.of(8, 9)),
                new Steal(Token.PEARL),
                new ChooseRoyal(12),
                new ChooseTarget(new Target.Market(3)),
                new ChooseTarget(new Target.MarketDeck()),
                new ChooseTarget(new Target.Deck(1)),
                new ActivateExtraTurn(10),
                new ActivateSteal(11, Token.GLASS),
                new ActivateBribe(12, 5),
                new ActivateDig(16, 2, 1, true),
                new ActivateDig(16, 3, 0, false),
                new EndTurn(),
                new Discard(Tokens.of(Token.GLASS, 2).plus(Token.WHITE, 1)));
        for (DuelMove move : moves) {
            String text = DuelCodec.encode(move);
            assertFalse(text.contains(" ") || text.contains("/") || text.isEmpty(), text);
            assertEquals(move, DuelCodec.decode(text), text);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "XX", "TK", "TK:a", "BY:1", "BY:1:0,0,0,0,0,0,0,0:q", "RS:9:z1", "ST:q", "AD:1:2",
            "CT:", "UP:x:1"})
    void malformedMovesAreRejected(String text) {
        assertThrows(IllegalArgumentException.class, () -> DuelCodec.decode(text));
    }
}
