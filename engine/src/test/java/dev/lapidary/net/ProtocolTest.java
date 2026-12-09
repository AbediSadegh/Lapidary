package dev.lapidary.net;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.Action.BuyCard;
import dev.lapidary.core.Action.FreeTake;
import dev.lapidary.core.Action.Pass;
import dev.lapidary.core.Action.Purchase;
import dev.lapidary.core.Action.ReserveCard;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.Action.TakeGems;
import dev.lapidary.core.Expansion;
import dev.lapidary.core.Gem;
import dev.lapidary.core.StrongholdMove;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.TradingPost;
import dev.lapidary.core.Turn;
import dev.lapidary.session.GameMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProtocolTest {

    @Test
    void turnsRoundTrip() {
        List<Turn> turns = List.of(
                Turn.of(new TakeGems(TokenSet.of(1, 0, 1, 0, 1))),
                new Turn(new TakeGems(TokenSet.of(Gem.RED, 2)), TokenSet.of(0, 1), Turn.NO_PATRON),
                new Turn(new ReserveCard(42), TokenSet.of(0, 0, 0, 0, 0, 1), Turn.NO_PATRON),
                Turn.of(new ReserveFromDeck(3)),
                new Turn(new BuyCard(90), TokenSet.EMPTY, 7),
                Turn.of(new Pass()),
                Turn.of(new TakeGems(TokenSet.of(Gem.BLUE, 2), Gem.GREEN)),
                Turn.of(new ReserveFromDeck(2, true, 1)),
                new Turn(new BuyCard(12, Purchase.NONE.withAssociation(Gem.RED).withGoldCards(List.of(101, 102))
                        .withFree(new FreeTake(7, null, new FreeTake(105, Gem.WHITE, null)))
                        .withStronghold(new StrongholdMove.Move(3, 4)).withPostGem(Gem.BLACK)),
                        new BuyCard(44, Purchase.NONE.withSacrifice(List.of(1, 2))), TokenSet.of(1), 2, TradingPost.MINT),
                Turn.of(new BuyCard(9, Purchase.NONE.withStronghold(new StrongholdMove.Remove(30)))),
                Turn.of(new BuyCard(9, Purchase.NONE.withStronghold(new StrongholdMove.Place(31)))));
        for (Turn turn : turns) {
            String text = Protocol.encodeTurn(turn);
            assertFalse(text.contains(" "), text);
            assertEquals(turn, Protocol.decodeTurn(text));
        }
        assertEquals("T:1,1,1,0,0,0/0,0,0,0,0,0/-1/-/-",
                Protocol.encodeTurn(Turn.of(new TakeGems(TokenSet.of(1, 1, 1)))));
        // Turns from the first protocol, without post or conquest, are still understood.
        assertEquals(Turn.of(new Pass()), Protocol.decodeTurn("P/0,0,0,0,0,0/-1"));
    }

    @Test
    void modesRoundTrip() {
        for (GameMode mode : List.of(GameMode.CLASSIC, GameMode.DUEL, GameMode.duel(true),
                GameMode.classic(EnumSet.of(Expansion.CITIES, Expansion.ORIENT)),
                GameMode.classic(EnumSet.allOf(Expansion.class)))) {
            String text = mode.encode();
            assertFalse(text.contains(" "), text);
            assertEquals(mode, Protocol.decodeMode(text));
        }
        assertThrows(ProtocolException.class, () -> Protocol.decodeMode("CHESS"));
        assertThrows(ProtocolException.class, () -> Protocol.decodeMode("CLASSIC:NOPE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "X", "T:1,1/0,0,0,0,0,0/-1", "B:x/0,0,0,0,0,0/-1", "Q:1/0,0,0,0,0,0/-1",
            "B:1/0,0,0,0,0,0", "B:1/0,0,0,0,0,0/z", "P/1/2/3", "P/0,0,0,0,0,0/-1/NOPE/-",
            "P/0,0,0,0,0,0/-1/-/T:1,1,1,0,0,0", "B:1;q=1/0,0,0,0,0,0/-1/-/-", "B:1;h=X1/0,0,0,0,0,0/-1/-/-"})
    void malformedTurnsAreRejected(String text) {
        assertThrows(ProtocolException.class, () -> Protocol.decodeTurn(text));
    }

    @Test
    void freeTextIsEncodedWithoutSpaces() {
        for (String text : List.of("Ada Lovelace", "héllo wörld: 100%", "a/b c\nd", "", "-", "~", "x:AI")) {
            String encoded = Protocol.encodeText(text);
            assertFalse(encoded.contains(" ") || encoded.contains("\n") || encoded.contains(":") || encoded.isEmpty());
            assertEquals(text, Protocol.decodeText(encoded));
        }
        assertThrows(ProtocolException.class, () -> Protocol.decodeText("%zz"));
    }

    @Test
    void messagesParse() {
        Protocol.Message m = Protocol.Message.parse("START 123 1 DUEL:COUNTERFEITERS Ada:HUMAN Bo:AI");
        assertEquals("START", m.command());
        assertEquals(123L, m.longField(0));
        assertEquals(1, m.intField(1));
        assertEquals(GameMode.duel(true), Protocol.decodeMode(m.field(2)));
        assertEquals("Bo:AI", m.field(4));
        assertThrows(ProtocolException.class, () -> m.field(5));
        assertThrows(ProtocolException.class, () -> Protocol.Message.parse("WELCOME x").intField(0));
        assertThrows(ProtocolException.class, () -> Protocol.Message.parse("  "));
    }

    @Test
    void seatKindsCarryTheComputersDifficulty() {
        assertEquals("HUMAN", Protocol.seatKind(null));
        assertEquals("AI-HARD", Protocol.seatKind(Difficulty.HARD));
        for (Difficulty difficulty : Difficulty.values()) {
            assertEquals(difficulty, Protocol.parseSeatKind(Protocol.seatKind(difficulty)));
        }
        assertEquals(null, Protocol.parseSeatKind("HUMAN"));
        assertThrows(ProtocolException.class, () -> Protocol.parseSeatKind("AI-GENIUS"));
        assertThrows(ProtocolException.class, () -> Protocol.parseSeatKind("AI"));
    }
}
