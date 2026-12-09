package dev.lapidary.core;

import dev.lapidary.core.Action.BuyCard;
import dev.lapidary.core.Action.Pass;
import dev.lapidary.core.Action.ReserveCard;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.Action.TakeGems;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static dev.lapidary.core.TestStates.edit;
import static dev.lapidary.core.TestStates.newGame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RulesTest {

    private static GameState play(GameState state, Action action) {
        return Rules.apply(state, Turn.of(action));
    }

    private static void assertIllegal(GameState state, Turn turn) {
        assertThrows(IllegalMoveException.class, () -> Rules.apply(state, turn));
    }

    private static void assertIllegal(GameState state, Action action) {
        assertIllegal(state, Turn.of(action));
    }

    @Nested
    class TakingGems {

        @Test
        void threeDifferentGemsMoveFromBankToPlayer() {
            GameState s = newGame(2);
            GameState after = play(s, new TakeGems(TokenSet.of(1, 1, 1, 0, 0)));
            assertEquals(TokenSet.of(1, 1, 1), after.player(0).tokens());
            assertEquals(TokenSet.of(3, 3, 3, 4, 4, 5), after.bank());
            assertEquals(1, after.currentPlayer());
        }

        @Test
        void applyDoesNotChangeTheOriginalState() {
            GameState s = newGame(2);
            play(s, new TakeGems(TokenSet.of(1, 1, 1, 0, 0)));
            assertEquals(TokenSet.EMPTY, s.player(0).tokens());
            assertEquals(0, s.currentPlayer());
        }

        @Test
        void twoOfTheSameColourNeedsFourInThePile() {
            GameState s = newGame(2); // 4 of each colour
            GameState after = play(s, new TakeGems(TokenSet.of(Gem.RED, 2)));
            assertEquals(2, after.player(0).tokens().get(Gem.RED));
            assertEquals(2, after.bank().get(Gem.RED));

            GameState three = TestStates.setBank(s, s.bank().with(Gem.RED, 3));
            assertIllegal(three, new TakeGems(TokenSet.of(Gem.RED, 2)));
        }

        @Test
        void mixedOrOversizedTakesAreIllegal() {
            GameState s = newGame(4);
            assertIllegal(s, new TakeGems(TokenSet.of(2, 1, 0, 0, 0)));
            assertIllegal(s, new TakeGems(TokenSet.of(1, 1, 1, 1, 0)));
            assertIllegal(s, new TakeGems(TokenSet.of(Gem.RED, 3)));
            assertIllegal(s, new TakeGems(TokenSet.EMPTY));
            assertIllegal(s, new TakeGems(TokenSet.of(-1, 1, 1)));
        }

        @Test
        void fewerThanThreeOnlyWhenColoursRunOut() {
            GameState s = newGame(2);
            assertIllegal(s, new TakeGems(TokenSet.of(1, 1)));
            assertIllegal(s, new TakeGems(TokenSet.of(Gem.WHITE, 1)));

            GameState twoColours = TestStates.setBank(s, TokenSet.of(0, 0, 2, 3, 0, 5));
            assertIllegal(twoColours, new TakeGems(TokenSet.of(Gem.RED, 1)));
            GameState after = play(twoColours, new TakeGems(TokenSet.of(0, 0, 1, 1)));
            assertEquals(TokenSet.of(0, 0, 1, 1), after.player(0).tokens());
        }

        @Test
        void goldCannotBeTaken() {
            GameState s = newGame(2);
            assertIllegal(s, new TakeGems(TokenSet.of(1, 1, 0, 0, 0, 1)));
        }

        @Test
        void cannotTakeFromAnEmptyPile() {
            GameState s = TestStates.setBank(newGame(2), TokenSet.of(0, 4, 4, 4, 4, 5));
            assertIllegal(s, new TakeGems(TokenSet.of(1, 1, 1)));
        }

        @Test
        void legalActionsListEveryTake() {
            List<Action> actions = Rules.legalActions(newGame(2));
            long threes = actions.stream().filter(a -> a instanceof TakeGems t && t.gems().max() == 1).count();
            long twos = actions.stream().filter(a -> a instanceof TakeGems t && t.gems().max() == 2).count();
            assertEquals(10, threes); // 5 choose 3
            assertEquals(5, twos);
        }
    }

    @Nested
    class Reserving {

        @Test
        void reservingFromDisplayRefillsTheSlotAndGivesGold() {
            GameState s = newGame(2);
            Card target = s.display(2).get(1);
            Card nextInDeck = s.deck(2).getFirst();
            GameState after = play(s, new ReserveCard(target.id()));
            PlayerState p = after.player(0);
            assertEquals(List.of(new Reservation(target, false)), p.reserved());
            assertEquals(1, p.tokens().get(Gem.GOLD));
            assertEquals(4, after.bank().get(Gem.GOLD));
            assertEquals(nextInDeck, after.display(2).get(1));
            assertEquals(s.deck(2).size() - 1, after.deck(2).size());
        }

        @Test
        void reservingFromDeckIsBlind() {
            GameState s = newGame(2);
            Card top = s.deck(3).getFirst();
            GameState after = play(s, new ReserveFromDeck(3));
            assertEquals(List.of(new Reservation(top, true)), after.player(0).reserved());
            assertEquals(s.display(3), after.display(3));
            assertEquals(1, after.player(0).tokens().get(Gem.GOLD));
        }

        @Test
        void reservingWithoutGoldLeftStillReserves() {
            GameState s = TestStates.setBank(newGame(2), TokenSet.of(4, 4, 4, 4, 4, 0));
            GameState after = play(s, new ReserveFromDeck(1));
            assertEquals(1, after.player(0).reserved().size());
            assertEquals(0, after.player(0).tokens().get(Gem.GOLD));
        }

        @Test
        void atMostThreeReservedCards() {
            GameState s = newGame(2);
            for (int i = 0; i < 3; i++) {
                s = TestStates.reserve(s, 0, s.deck(1).get(i), true);
            }
            assertIllegal(s, new ReserveFromDeck(2));
            assertIllegal(s, new ReserveCard(s.display(1).getFirst().id()));
            GameState full = s;
            assertTrue(Rules.legalActions(full).stream()
                    .noneMatch(a -> a instanceof ReserveCard || a instanceof ReserveFromDeck));
        }

        @Test
        void cannotReserveFromAnEmptyDeckOrAMissingCard() {
            GameState s = edit(newGame(2), d -> d.decks.get(2).clear());
            assertIllegal(s, new ReserveFromDeck(3));
            assertIllegal(s, new ReserveFromDeck(4));
            assertIllegal(s, new ReserveCard(s.deck(1).getFirst().id()));
        }
    }

    @Nested
    class Buying {

        @Test
        void bonusesDiscountTheCostAndPaymentReturnsToTheBank() {
            Card target = TestStates.find(2, Gem.BLUE, 3); // costs 6 Sapphire
            GameState s = TestStates.showCard(newGame(2), target);
            s = TestStates.giveBonuses(s, 0, TokenSet.of(Gem.BLUE, 2));
            s = TestStates.setTokens(s, 0, TokenSet.of(Gem.BLUE, 4));
            s = TestStates.setBank(s, s.bank().with(Gem.BLUE, 0));

            assertEquals(TokenSet.of(Gem.BLUE, 4), Rules.payment(s.player(0), target).orElseThrow());
            GameState after = play(s, new BuyCard(target.id()));
            PlayerState p = after.player(0);
            assertEquals(TokenSet.EMPTY, p.tokens());
            assertEquals(4, after.bank().get(Gem.BLUE));
            assertTrue(p.purchased().contains(target));
            assertEquals(3, p.points());
            assertEquals(3, p.bonuses().get(Gem.BLUE));
        }

        @Test
        void goldCoversWhatIsMissing() {
            Card target = TestStates.find(2, Gem.BLUE, 3); // 6 Sapphire
            GameState s = TestStates.showCard(newGame(2), target);
            s = TestStates.setTokens(s, 0, TokenSet.of(0, 4, 0, 0, 0, 2));
            assertEquals(TokenSet.of(0, 4, 0, 0, 0, 2), Rules.payment(s.player(0), target).orElseThrow());
            GameState after = play(s, new BuyCard(target.id()));
            assertEquals(TokenSet.EMPTY, after.player(0).tokens());
            assertEquals(s.bank().get(Gem.GOLD) + 2, after.bank().get(Gem.GOLD));
            assertEquals(s.bank().get(Gem.BLUE) + 4, after.bank().get(Gem.BLUE));
        }

        @Test
        void colouredGemsAreSpentBeforeGold() {
            Card target = TestStates.find(2, Gem.BLUE, 3); // 6 Sapphire
            GameState s = TestStates.showCard(newGame(2), target);
            s = TestStates.setTokens(s, 0, TokenSet.of(0, 6, 0, 0, 0, 3));
            assertEquals(TokenSet.of(Gem.BLUE, 6), Rules.payment(s.player(0), target).orElseThrow());
        }

        @Test
        void unaffordableCardsCannotBeBought() {
            Card target = TestStates.find(2, Gem.BLUE, 3);
            GameState s = TestStates.showCard(newGame(2), target);
            s = TestStates.setTokens(s, 0, TokenSet.of(0, 4, 0, 0, 0, 1));
            assertFalse(Rules.canAfford(s.player(0), target));
            assertIllegal(s, new BuyCard(target.id()));
        }

        @Test
        void freeCardsWithEnoughBonuses() {
            Card target = TestStates.find(2, Gem.BLUE, 3);
            GameState s = TestStates.showCard(newGame(2), target);
            s = TestStates.giveBonuses(s, 0, TokenSet.of(Gem.BLUE, 6));
            assertEquals(TokenSet.EMPTY, Rules.payment(s.player(0), target).orElseThrow());
            GameState after = play(s, new BuyCard(target.id()));
            assertTrue(after.player(0).purchased().contains(target));
        }

        @Test
        void buyingFromDisplayRefillsTheSlot() {
            GameState s = newGame(2);
            Card target = s.display(1).get(2);
            s = TestStates.setTokens(s, 0, target.cost());
            Card next = s.deck(1).getFirst();
            GameState after = play(s, new BuyCard(target.id()));
            assertEquals(next, after.display(1).get(2));
        }

        @Test
        void emptyDeckLeavesAnEmptySlot() {
            GameState s = edit(newGame(2), d -> d.decks.get(0).clear());
            Card target = s.display(1).get(2);
            s = TestStates.setTokens(s, 0, target.cost());
            GameState after = play(s, new BuyCard(target.id()));
            assertNull(after.display(1).get(2));
            assertTrue(Rules.legalActions(after).stream().noneMatch(a -> a instanceof ReserveFromDeck r && r.tier() == 1));
        }

        @Test
        void reservedCardsCanBeBoughtOnlyByTheirOwner() {
            Card target = newGame(2).deck(3).get(5);
            GameState s = TestStates.reserve(newGame(2), 0, target, true);
            s = TestStates.setTokens(s, 0, target.cost());
            s = TestStates.setTokens(s, 1, target.cost());
            GameState after = play(s, new BuyCard(target.id()));
            assertTrue(after.player(0).reserved().isEmpty());
            assertTrue(after.player(0).purchased().contains(target));

            GameState opponentsTurn = TestStates.setCurrent(s, 1);
            assertIllegal(opponentsTurn, new BuyCard(target.id()));
        }

        @Test
        void cardsInDecksCannotBeBought() {
            GameState s = newGame(2);
            Card hidden = s.deck(1).getFirst();
            s = TestStates.setTokens(s, 0, hidden.cost());
            assertIllegal(s, new BuyCard(hidden.id()));
        }
    }

    @Nested
    class TokenLimit {

        private final GameState nineTokens = TestStates.setTokens(newGame(4), 0, TokenSet.of(2, 2, 2, 2, 1));

        @Test
        void excessTokensMustBeReturned() {
            Action take = new TakeGems(TokenSet.of(1, 1, 1));
            GameState acted = Rules.afterAction(nineTokens, take);
            assertEquals(2, Rules.excessTokens(acted));
            assertIllegal(nineTokens, Turn.of(take));
            assertIllegal(nineTokens, new Turn(take, TokenSet.of(Gem.RED, 1), Turn.NO_PATRON));
            assertIllegal(nineTokens, new Turn(take, TokenSet.of(Gem.RED, 3), Turn.NO_PATRON));
            assertIllegal(nineTokens, new Turn(take, TokenSet.of(Gem.GOLD, 2), Turn.NO_PATRON));

            GameState after = Rules.apply(nineTokens, new Turn(take, TokenSet.of(0, 0, 0, 2), Turn.NO_PATRON));
            assertEquals(10, after.player(0).tokens().total());
            assertEquals(TokenSet.of(3, 3, 3, 0, 1), after.player(0).tokens());
            assertEquals(nineTokens.bank().get(Gem.RED) + 2, after.bank().get(Gem.RED));
        }

        @Test
        void justTakenTokensMayBeReturned() {
            Action take = new TakeGems(TokenSet.of(0, 0, 0, 0, 2));
            GameState after = Rules.apply(nineTokens, new Turn(take, TokenSet.of(0, 0, 0, 0, 1), Turn.NO_PATRON));
            assertEquals(TokenSet.of(2, 2, 2, 2, 2), after.player(0).tokens());
        }

        @Test
        void tokensMayNotBeReturnedVoluntarily() {
            GameState s = TestStates.setTokens(newGame(2), 0, TokenSet.of(1, 1));
            assertIllegal(s, new Turn(new TakeGems(TokenSet.of(0, 0, 1, 1, 1)), TokenSet.of(1), Turn.NO_PATRON));
        }

        @Test
        void reservingGoldCanAlsoExceedTheLimit() {
            GameState s = TestStates.setTokens(newGame(2), 0, TokenSet.of(2, 2, 2, 2, 2));
            Action reserve = new ReserveFromDeck(1);
            assertIllegal(s, Turn.of(reserve));
            GameState after = Rules.apply(s, new Turn(reserve, TokenSet.of(Gem.WHITE, 1), Turn.NO_PATRON));
            assertEquals(10, after.player(0).tokens().total());
            assertEquals(1, after.player(0).tokens().get(Gem.GOLD));
        }
    }

    @Nested
    class Patrons {

        /**
         * Three patrons on the table, chosen so that the first needs green and red, the second
         * blue and green, and the third (white and black) is never met by the other two together.
         */
        private GameState nearPatron(int extraPatronsSatisfied) {
            GameState s = TestStates.edit(newGame(2), d -> {
                d.patrons.clear();
                for (int id : List.of(4, 5, 7)) {
                    d.patrons.add(CardLibrary.patron(id).orElseThrow());
                }
            });
            Patron first = s.patrons().getFirst();
            TokenSet bonuses = first.requirement();
            for (int i = 1; i <= extraPatronsSatisfied; i++) {
                TokenSet req = s.patrons().get(i).requirement();
                for (Gem g : Gem.COLORS) {
                    bonuses = bonuses.with(g, Math.max(bonuses.get(g), req.get(g)));
                }
            }
            return TestStates.giveBonuses(s, 0, bonuses);
        }

        @Test
        void patronVisitsAutomaticallyAtEndOfTurn() {
            GameState s = nearPatron(0);
            Patron patron = s.patrons().getFirst();
            assertEquals(List.of(patron), Rules.eligiblePatrons(s));
            int before = s.player(0).points();
            GameState after = play(s, new TakeGems(TokenSet.of(1, 1, 1)));
            assertEquals(List.of(patron), after.player(0).patrons());
            assertEquals(before + 3, after.player(0).points());
            assertFalse(after.patrons().contains(patron));
        }

        @Test
        void onlyOnePatronPerTurnAndThePlayerChooses() {
            GameState s = nearPatron(1);
            assertEquals(2, Rules.eligiblePatrons(s).size());
            Patron second = s.patrons().get(1);
            Action take = new TakeGems(TokenSet.of(1, 1, 1));
            GameState after = Rules.apply(s, new Turn(take, TokenSet.EMPTY, second.id()));
            assertEquals(List.of(second), after.player(0).patrons());
            assertTrue(after.patrons().contains(s.patrons().getFirst()));

            // The other patron comes on the player's next turn.
            GameState next = play(after, new TakeGems(TokenSet.of(0, 0, 1, 1, 1)));
            GameState later = play(next, new TakeGems(TokenSet.of(0, 0, 1, 1, 1)));
            assertEquals(2, later.player(0).patrons().size());
        }

        @Test
        void choosingAnIneligiblePatronIsIllegal() {
            GameState s = nearPatron(0);
            Patron other = s.patrons().get(2);
            assertIllegal(s, new Turn(new TakeGems(TokenSet.of(1, 1, 1)), TokenSet.EMPTY, other.id()));
            assertIllegal(newGame(2), new Turn(new TakeGems(TokenSet.of(1, 1, 1)), TokenSet.EMPTY, 999));
        }

        @Test
        void buyingTheLastBonusTriggersTheVisitThatTurn() {
            GameState game = newGame(2);
            Patron patron = game.patrons().getFirst();
            Gem missing = Gem.COLORS.stream().filter(g -> patron.requirement().get(g) > 0).findFirst().orElseThrow();
            GameState s = TestStates.giveBonuses(game, 0, patron.requirement().plus(missing, -1));
            Card bonusCard = CardLibrary.tier(1).stream()
                    .filter(c -> c.bonus() == missing && s.displayedCard(c.id()).isEmpty())
                    .findFirst().orElseThrow();
            GameState shown = TestStates.showCard(s, bonusCard);
            GameState rich = TestStates.setTokens(shown, 0, bonusCard.cost());
            assertTrue(Rules.eligiblePatrons(rich).isEmpty());
            GameState after = play(rich, new BuyCard(bonusCard.id()));
            assertTrue(after.player(0).patrons().contains(patron));
        }
    }

    @Nested
    class EndOfGame {

        @Test
        void roundIsCompletedAfterSomeoneReachesFifteen() {
            GameState s = TestStates.addPoints(newGame(3), 0, 15);
            GameState afterFirst = play(s, new TakeGems(TokenSet.of(1, 1, 1)));
            assertTrue(afterFirst.isFinalRound());
            assertFalse(afterFirst.isGameOver());
            GameState afterSecond = play(afterFirst, new TakeGems(TokenSet.of(1, 1, 1)));
            assertFalse(afterSecond.isGameOver());
            GameState afterThird = play(afterSecond, new TakeGems(TokenSet.of(1, 1, 1)));
            assertTrue(afterThird.isGameOver());
            assertEquals(List.of(0), afterThird.winners());
            assertTrue(Rules.legalActions(afterThird).isEmpty());
            assertIllegal(afterThird, new TakeGems(TokenSet.of(1, 1, 1)));
        }

        @Test
        void lastPlayerReachingFifteenEndsTheGameAtOnce() {
            GameState s = TestStates.setCurrent(TestStates.addPoints(newGame(2), 1, 16), 1);
            GameState after = play(s, new TakeGems(TokenSet.of(1, 1, 1)));
            assertTrue(after.isGameOver());
            assertEquals(List.of(1), after.winners());
        }

        @Test
        void tieGoesToFewerPurchasedCards() {
            GameState s = TestStates.addPoints(newGame(2), 0, 15);
            // Player 1 gets 15 points from more cards: fifteen one-point tier I cards would be too many,
            // so use a 5 + 5 + 5 hand for player 0 and 3+3+3+3+3 for player 1.
            s = edit(s, d -> {
                d.players.set(0, PlayerState.fresh("Ada"));
                d.players.set(1, PlayerState.fresh("Bo"));
            });
            List<Card> fives = CardLibrary.tier(3).stream().filter(c -> c.points() == 5).limit(3).toList();
            List<Card> threes = CardLibrary.tier(3).stream().filter(c -> c.points() == 3).limit(5).toList();
            s = edit(s, d -> {
                PlayerState a = d.players.get(0);
                for (Card c : fives) {
                    a = a.withPurchase(c);
                }
                PlayerState b = d.players.get(1);
                for (Card c : threes) {
                    b = b.withPurchase(c);
                }
                d.players.set(0, a);
                d.players.set(1, b);
            });
            GameState first = play(s, new TakeGems(TokenSet.of(1, 1, 1)));
            GameState end = play(first, new TakeGems(TokenSet.of(1, 1, 1)));
            assertTrue(end.isGameOver());
            assertEquals(List.of(0), end.winners());
        }

        @Test
        void fullTieIsSharedVictory() {
            GameState s = TestStates.addPoints(newGame(2), 0, 15);
            s = TestStates.addPoints(s, 1, 15);
            GameState end = play(play(s, new TakeGems(TokenSet.of(1, 1, 1))), new TakeGems(TokenSet.of(1, 1, 1)));
            assertEquals(List.of(0, 1), end.winners());
        }

        @Test
        void noWinnersBeforeTheEnd() {
            assertTrue(newGame(2).winners().isEmpty());
        }
    }

    @Nested
    class Passing {

        @Test
        void passIsOnlyLegalWhenNothingElseIs() {
            assertIllegal(newGame(2), new Pass());

            GameState stuck = edit(newGame(2), d -> {
                d.bank = TokenSet.EMPTY;
                d.decks.forEach(List::clear);
                d.display.forEach(row -> row.replaceAll(c -> null));
            });
            assertEquals(List.of(new Pass()), Rules.legalActions(stuck));
            GameState after = play(stuck, new Pass());
            assertEquals(1, after.currentPlayer());
        }
    }

    @Test
    void everyListedActionIsLegal() {
        GameState s = newGame(4);
        s = TestStates.setTokens(s, 0, TokenSet.of(1, 1, 1, 1, 1, 1));
        s = TestStates.reserve(s, 0, s.deck(1).getFirst(), true);
        for (Action action : Rules.legalActions(s)) {
            GameState acted = Rules.afterAction(s, action);
            assertEquals(s.currentPlayer(), acted.currentPlayer());
            assertTrue(Rules.checkAction(s, action).isEmpty(), action.toString());
        }
    }

    @Test
    void cardsAreConservedThroughAGame() {
        GameState s = newGame(2);
        for (int i = 0; i < 30 && !s.isGameOver(); i++) {
            List<Action> actions = Rules.legalActions(s);
            Action action = actions.get((i * 7) % actions.size());
            GameState acted = Rules.afterAction(s, action);
            int excess = Rules.excessTokens(acted);
            TokenSet discards = TokenSet.EMPTY;
            TokenSet held = acted.current().tokens();
            for (Gem g : Gem.values()) {
                int n = Math.min(excess - discards.total(), held.get(g));
                discards = discards.plus(g, n);
            }
            s = Rules.apply(s, new Turn(action, discards, Turn.NO_PATRON));
            assertEquals(90, countCards(s));
            assertEquals(4 * 5 + 5, countTokens(s));
        }
    }

    private static int countCards(GameState s) {
        int n = 0;
        for (int tier = 1; tier <= 3; tier++) {
            n += s.deck(tier).size();
            n += (int) s.display(tier).stream().filter(java.util.Objects::nonNull).count();
        }
        for (PlayerState p : s.players()) {
            n += p.purchased().size() + p.reserved().size();
        }
        return n;
    }

    private static int countTokens(GameState s) {
        return s.bank().total() + s.players().stream().mapToInt(p -> p.tokens().total()).sum();
    }
}
