package dev.lapidary.ui;

import dev.lapidary.ai.AiPlayer;
import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.Action;
import dev.lapidary.core.Action.BuyCard;
import dev.lapidary.core.Action.Pass;
import dev.lapidary.core.Action.ReserveCard;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.Action.TakeGems;
import dev.lapidary.core.Card;
import dev.lapidary.core.CardLibrary;
import dev.lapidary.core.Expansion;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Gem;
import dev.lapidary.core.Rules;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.Turn;
import dev.lapidary.ui.TurnEffects.Piece;
import dev.lapidary.ui.TurnEffects.Place;
import dev.lapidary.ui.TurnEffects.Transfer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TurnEffectsTest {

    private static GameState newGame() {
        return GameState.newGame(List.of("Ada", "Bo", "Cy"), 7L);
    }

    @Test
    void takingGemsMovesEachTokenFromTheBankToThePlayer() {
        GameState before = newGame();
        Turn turn = Turn.of(new TakeGems(TokenSet.ofEach(List.of(Gem.WHITE, Gem.RED, Gem.BLACK))));
        List<Transfer> moves = TurnEffects.of(before, turn, Rules.apply(before, turn));

        assertEquals(List.of(
                new Transfer(Piece.TOKEN, new Place.Bank(Gem.WHITE), new Place.Tokens(0, Gem.WHITE), Gem.WHITE, 0),
                new Transfer(Piece.TOKEN, new Place.Bank(Gem.RED), new Place.Tokens(0, Gem.RED), Gem.RED, 0),
                new Transfer(Piece.TOKEN, new Place.Bank(Gem.BLACK), new Place.Tokens(0, Gem.BLACK), Gem.BLACK, 0)),
                moves);
    }

    @Test
    void reservingFromTheDisplayMovesTheCardAndPaysAGold() {
        GameState before = newGame();
        Card card = before.display(2).get(1);
        Turn turn = Turn.of(new ReserveCard(card.id()));
        List<Transfer> moves = TurnEffects.of(before, turn, Rules.apply(before, turn));

        assertEquals(List.of(
                new Transfer(Piece.CARD, new Place.Display(card.id()), new Place.Reserved(0, 0), null, card.id()),
                new Transfer(Piece.TOKEN, new Place.Bank(Gem.GOLD), new Place.Tokens(0, Gem.GOLD), Gem.GOLD, 0)),
                moves);
    }

    @Test
    void reservingFromADeckMovesACardBack() {
        GameState before = newGame();
        Card top = before.deck(3).getFirst();
        Turn turn = Turn.of(new ReserveFromDeck(3));
        List<Transfer> moves = TurnEffects.of(before, turn, Rules.apply(before, turn));

        assertEquals(new Transfer(Piece.CARD_BACK, new Place.Deck(3, false), new Place.Reserved(0, 0), null, top.id()),
                moves.getFirst());
    }

    @Test
    void passingMovesNothing() {
        GameState before = newGame();
        assertTrue(TurnEffects.of(before, Turn.of(new Pass()), before).isEmpty());
    }

    /**
     * Over whole games, the planned movements must account exactly for every token, card and
     * patron that changed hands.
     */
    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3, 4, 5})
    void transfersAccountForEveryChangeInWholeGames(long seed) {
        List<String> names = List.of("Ada", "Bo", "Cy", "Di").subList(0, 2 + (int) (seed % 3));
        Set<Expansion> modules = seed % 2 == 0 ? EnumSet.allOf(Expansion.class)
                : seed == 3 ? EnumSet.of(Expansion.ORIENT, Expansion.STRONGHOLDS) : Set.of();
        GameState state = GameState.newGame(names, seed, modules);
        AiPlayer[] players = new AiPlayer[names.size()];
        for (int i = 0; i < players.length; i++) {
            players[i] = new AiPlayer(Difficulty.values()[(int) ((seed + i) % 3)], seed * 31 + i);
        }
        int turns = 0;
        while (!state.isGameOver() && turns++ < 400) {
            int seat = state.currentPlayer();
            Turn turn = players[seat].chooseTurn(state);
            GameState after = Rules.apply(state, turn);
            check(state, turn, after, TurnEffects.of(state, turn, after));
            state = after;
        }
        assertTrue(state.isGameOver(), "the game should finish");
    }

    private static void check(GameState before, Turn turn, GameState after, List<Transfer> moves) {
        int seat = before.currentPlayer();
        for (Gem gem : Gem.values()) {
            int gained = after.player(seat).tokens().get(gem) - before.player(seat).tokens().get(gem);
            long in = moves.stream().filter(m -> m.to().equals(new Place.Tokens(seat, gem))).count();
            long out = moves.stream().filter(m -> m.from().equals(new Place.Tokens(seat, gem))).count();
            assertEquals(gained, in - out, gem + " tokens of " + turn);
            int bankChange = after.bank().get(gem) - before.bank().get(gem);
            assertEquals(-gained, bankChange, "bank " + gem);
        }
        List<Transfer> cards = moves.stream().filter(m -> m.piece() == Piece.CARD || m.piece() == Piece.CARD_BACK).toList();
        int conquered = turn.conquest() == null ? 0 : cardsOf(turn.conquest());
        cards = cards.subList(0, cards.size() - conquered);
        switch (turn.action()) {
            case BuyCard buy -> {
                int id = buy.cardId();
                Transfer card = cards.getFirst();
                assertEquals(id, card.id());
                boolean wasShown = before.displayedCard(id).isPresent();
                assertEquals(wasShown, card.from() instanceof Place.Display, "source of " + turn);
                Card bought = CardLibrary.card(id).orElseThrow();
                // A conquest may sacrifice the card again in the same turn: its colour is the one it had on arrival.
                Gem color = Rules.afterAction(before, turn.action()).player(seat).colorOf(bought);
                assertTrue(card.to() instanceof Place.Bonus(int s, Gem g) && s == seat
                        && g == (color == null ? Gem.GOLD : color), () -> card + " for " + turn + ", colour " + color);
                assertEquals(cardsOf(buy), cards.size());
            }
            case ReserveCard(int id) -> {
                assertEquals(1, cards.size());
                assertEquals(Piece.CARD, cards.getFirst().piece());
                assertReservedAt(after, seat, cards.getFirst());
            }
            case ReserveFromDeck r -> {
                assertEquals(1, cards.size());
                assertEquals(new Place.Deck(r.tier(), r.orient()), cards.getFirst().from());
                assertReservedAt(after, seat, cards.getFirst());
            }
            case TakeGems t -> assertTrue(cards.isEmpty());
            case Pass p -> assertTrue(cards.isEmpty());
        }
        long patrons = moves.stream().filter(m -> m.piece() == Piece.PATRON).count();
        assertEquals(after.player(seat).patrons().size() - before.player(seat).patrons().size(), patrons);
    }

    /** The cards a purchase moves: the card bought and those it takes for free. */
    private static int cardsOf(BuyCard buy) {
        int n = 1;
        for (Action.FreeTake t = buy.purchase().free(); t != null; t = t.next()) {
            n++;
        }
        return n;
    }

    private static void assertReservedAt(GameState after, int seat, Transfer move) {
        Place.Reserved place = (Place.Reserved) move.to();
        assertEquals(seat, place.seat());
        assertEquals(move.id(), after.player(seat).reserved().get(place.index()).card().id());
    }
}
