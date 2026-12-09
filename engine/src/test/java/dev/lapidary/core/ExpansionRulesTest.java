package dev.lapidary.core;

import dev.lapidary.core.Action.BuyCard;
import dev.lapidary.core.Action.FreeTake;
import dev.lapidary.core.Action.Purchase;
import dev.lapidary.core.Action.ReserveCard;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.Action.TakeGems;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static dev.lapidary.core.TestStates.addPoints;
import static dev.lapidary.core.TestStates.card;
import static dev.lapidary.core.TestStates.edit;
import static dev.lapidary.core.TestStates.garrison;
import static dev.lapidary.core.TestStates.giveBonuses;
import static dev.lapidary.core.TestStates.givePost;
import static dev.lapidary.core.TestStates.givePurchased;
import static dev.lapidary.core.TestStates.newGame;
import static dev.lapidary.core.TestStates.setCurrent;
import static dev.lapidary.core.TestStates.setTokens;
import static dev.lapidary.core.TestStates.showCard;
import static dev.lapidary.core.TestStates.showOrient;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rules of the four modules of the classic game: Orient, Cities, Trading Posts, Strongholds. */
class ExpansionRulesTest {

    private static final TakeGems TAKE_THREE = new TakeGems(TokenSet.of(1, 1, 1));

    private static void assertIllegal(GameState state, Action action) {
        assertThrows(IllegalMoveException.class, () -> Rules.afterAction(state, action), action::toString);
    }

    private static void assertIllegal(GameState state, Turn turn) {
        assertThrows(IllegalMoveException.class, () -> Rules.apply(state, turn), turn::toString);
    }

    /** A card's cost less {@code n} gems, taken from its largest colours. */
    private static TokenSet costLess(Card card, int n) {
        TokenSet t = card.cost();
        for (int i = 0; i < n; i++) {
            TokenSet current = t;
            Gem most = Gem.COLORS.stream().max(Comparator.comparingInt(current::get)).orElseThrow();
            t = t.plus(most, -1);
        }
        return t;
    }

    private static List<Integer> ids(List<Card> cards) {
        return cards.stream().map(Card::id).toList();
    }

    @Nested
    class Setup {

        @Test
        void orientCardsAreDealtBesideTheBaseRows() {
            GameState g = newGame(3, Expansion.ORIENT);
            for (int tier = 1; tier <= GameState.TIERS; tier++) {
                assertEquals(GameState.ORIENT_SLOTS, g.orientDisplay(tier).size());
                assertEquals(CardLibrary.ORIENT_PER_TIER - GameState.ORIENT_SLOTS, g.orientDeck(tier).size());
                assertEquals(GameState.DISPLAY_SLOTS + GameState.ORIENT_SLOTS, g.faceUp(tier).size());
                int t = tier;
                assertTrue(g.orientDeck(tier).stream().allMatch(c -> c.tier() == t && c.isOrient()));
            }
            GameState plain = newGame(3);
            assertTrue(plain.orientDisplay(1).isEmpty());
            assertTrue(plain.orientDeck(1).isEmpty());
        }

        @Test
        void theOrientCardsAreThirtyDistinctCards() {
            List<Card> orient = CardLibrary.orientCards();
            assertEquals(3 * CardLibrary.ORIENT_PER_TIER, orient.size());
            assertEquals(orient.size(), new HashSet<>(ids(orient)).size());
            for (CardKind kind : List.of(CardKind.DOUBLE_GOLD, CardKind.JOKER, CardKind.JOKER_TAKE,
                    CardKind.DOUBLE_BONUS, CardKind.TAKE, CardKind.SACRIFICE)) {
                assertEquals(5, orient.stream().filter(c -> c.kind() == kind).count(), kind.name());
            }
            orient.forEach(c -> assertEquals(c, CardLibrary.card(c.id()).orElseThrow()));
        }

        @Test
        void citiesReplaceThePatrons() {
            GameState g = newGame(4, Expansion.CITIES);
            assertTrue(g.patrons().isEmpty());
            assertEquals(GameState.CITIES_IN_PLAY, g.cities().size());
            assertEquals(GameState.CITIES_IN_PLAY, g.cities().stream().map(City::tile).distinct().count());
        }

        @Test
        void eachBoxAddsItsOwnPatron() {
            assertEquals(CardLibrary.PATRON_COUNT, CardLibrary.patrons(Set.of()).size());
            List<Integer> silk = CardLibrary.patrons(Set.of(Expansion.TRADING_POSTS)).stream().map(Patron::id).toList();
            assertTrue(silk.contains(CardLibrary.SILK_ROAD_PATRON));
            assertFalse(silk.contains(CardLibrary.SUN_NEVER_SETS_PATRON));
            List<Integer> sun = CardLibrary.patrons(Set.of(Expansion.STRONGHOLDS)).stream().map(Patron::id).toList();
            assertTrue(sun.contains(CardLibrary.SUN_NEVER_SETS_PATRON));
            assertEquals(CardLibrary.PATRON_COUNT + 2, CardLibrary.patrons(EnumSet.allOf(Expansion.class)).size());
            assertEquals(3, newGame(2, Expansion.ORIENT).patrons().size(), "players + 1 patrons");
        }

        @Test
        void theSameSeedDealsTheSameExpandedGame() {
            Expansion[] all = Expansion.values();
            GameState a = newGame(3, all);
            GameState b = newGame(3, all);
            for (int tier = 1; tier <= GameState.TIERS; tier++) {
                assertEquals(a.faceUp(tier), b.faceUp(tier));
                assertEquals(a.orientDeck(tier), b.orientDeck(tier));
            }
            assertEquals(a.cities(), b.cities());
            assertEquals(newGame(3).display(1), a.display(1), "modules do not change the base deal");
        }
    }

    @Nested
    class Orient {

        private final GameState base = newGame(2, Expansion.ORIENT);

        @Test
        void goldCardsAreDiscardedToPayTwoGoldEach() {
            Card target = CardLibrary.tier(1).getFirst();
            GameState g = showCard(givePurchased(base, 0, card(101), null), target);
            g = setTokens(g, 0, costLess(target, 2));
            assertEquals(0, g.player(0).bonuses().total(), "gold cards carry no bonus");
            assertTrue(Rules.canAfford(g.player(0), target));
            assertTrue(Rules.payment(g.player(0), target).isEmpty(), "not without the gold card");
            assertIllegal(g, new BuyCard(target.id()));

            GameState after = Rules.afterAction(g, new BuyCard(target.id(), Purchase.NONE.withGoldCards(List.of(101))));
            assertEquals(List.of(target.id()), ids(after.player(0).purchased()));
            assertEquals(TokenSet.EMPTY, after.player(0).tokens());
            assertEquals(g.bank().plus(costLess(target, 2)), after.bank());
        }

        @Test
        void goldCardsAndGoldTokensCombine() {
            Card target = CardLibrary.tier(1).getFirst();
            GameState g = showCard(givePurchased(base, 0, card(101), null), target);
            g = setTokens(g, 0, costLess(target, 3).with(Gem.GOLD, 1));
            GameState after = Rules.afterAction(g, new BuyCard(target.id(), Purchase.NONE.withGoldCards(List.of(101))));
            assertEquals(TokenSet.EMPTY, after.player(0).tokens());
            assertEquals(g.bank().get(Gem.GOLD) + 1, after.bank().get(Gem.GOLD));
        }

        @Test
        void discardingMoreGoldCardsThanNeededIsIllegal() {
            Card target = CardLibrary.tier(1).getFirst();
            GameState g = givePurchased(givePurchased(base, 0, card(101), null), 0, card(102), null);
            g = setTokens(showCard(g, target), 0, costLess(target, 2));
            assertIllegal(g, new BuyCard(target.id(), Purchase.NONE.withGoldCards(List.of(101, 102))));
            assertIllegal(g, new BuyCard(target.id(), Purchase.NONE.withGoldCards(List.of(101, 101))));
            assertEquals(List.of(101), Purchases.fewestGoldCards(g.player(0), target));
        }

        @Test
        void jokersCopyAColourTheBuyerOwns() {
            Card joker = card(106);
            GameState g = showOrient(giveBonuses(base, 0, TokenSet.of(Gem.RED, 1)), joker);
            g = setTokens(g, 0, joker.cost());
            assertIllegal(g, new BuyCard(joker.id()));
            assertIllegal(g, new BuyCard(joker.id(), Purchase.NONE.withAssociation(Gem.BLUE)));
            assertIllegal(g, new BuyCard(joker.id(), Purchase.NONE.withAssociation(Gem.GOLD)));
            GameState after = Rules.afterAction(g, new BuyCard(joker.id(), Purchase.NONE.withAssociation(Gem.RED)));
            assertEquals(2, after.player(0).bonuses().get(Gem.RED));
            assertEquals(Gem.RED, after.player(0).colorOf(joker));
            assertNotEquals(joker, after.orientDisplay(1).getFirst(), "the Orient slot is refilled");
        }

        @Test
        void jokersNeedABonusToCopy() {
            Card joker = card(106);
            GameState g = setTokens(showOrient(base, joker), 0, joker.cost());
            assertFalse(Rules.canAfford(g.player(0), joker));
            assertThrows(IllegalMoveException.class,
                    () -> Purchases.complete(g, joker.id(), false, List.of(), Purchases.FIRST));
            assertIllegal(g, new BuyCard(joker.id(), Purchase.NONE.withAssociation(Gem.RED)));
        }

        @Test
        void copyAndTakeCardsAlsoTakeATierOneCard() {
            Card card = card(111);
            GameState g = showOrient(giveBonuses(base, 0, TokenSet.of(Gem.RED, 1)), card);
            g = setTokens(g, 0, card.cost());
            Card free = g.display(1).getFirst();
            Purchase copy = Purchase.NONE.withAssociation(Gem.RED);
            assertIllegal(g, new BuyCard(card.id(), copy));
            Card tierTwo = g.display(2).getFirst();
            assertIllegal(g, new BuyCard(card.id(), copy.withFree(new FreeTake(tierTwo.id(), null, null))));

            GameState after = Rules.afterAction(g, new BuyCard(card.id(), copy.withFree(new FreeTake(free.id(), null, null))));
            assertTrue(ids(after.player(0).purchased()).containsAll(List.of(card.id(), free.id())));
            assertNotNull(after.display(1).getFirst());
            assertNotEquals(free, after.display(1).getFirst());
            assertEquals(g.deck(1).size() - 1, after.deck(1).size());
        }

        @Test
        void doubleBonusCardsCountTwice() {
            Card card = card(116);
            GameState g = setTokens(showOrient(base, card), 0, card.cost());
            GameState after = Rules.afterAction(g, new BuyCard(card.id()));
            assertEquals(2, after.player(0).bonuses().get(card.bonus()));
            assertEquals(2, after.player(0).bonuses().total());
            assertEquals(1, after.player(0).points());
        }

        @Test
        void takeCardsChainThroughTheCardsTheyTake() {
            Card take = card(121);
            Card copyAndTake = card(111);
            GameState g = showOrient(showOrient(giveBonuses(base, 0, TokenSet.of(Gem.RED, 1)), take), copyAndTake);
            g = setTokens(g, 0, take.cost());
            Card tierOne = g.display(1).getFirst();
            assertIllegal(g, new BuyCard(take.id()));
            assertIllegal(g, new BuyCard(take.id(), Purchase.NONE.withFree(new FreeTake(copyAndTake.id(), Gem.RED, null))));

            GameState after = Rules.afterAction(g, new BuyCard(take.id(), Purchase.NONE.withFree(
                    new FreeTake(copyAndTake.id(), Gem.RED, new FreeTake(tierOne.id(), null, null)))));
            assertTrue(ids(after.player(0).purchased()).containsAll(List.of(take.id(), copyAndTake.id(), tierOne.id())));
            assertEquals(g.player(0).points() + take.points(), after.player(0).points() - tierOne.points());

            BuyCard completed = Purchases.complete(g, take.id(), false, List.of(), Purchases.FIRST);
            assertNotNull(completed.purchase().free());
            Rules.afterAction(g, completed);
        }

        @Test
        void sacrificeCardsCostTwoCardsOfTheirColourCopiesFirst() {
            Card shrine = card(126);
            Gem color = shrine.sacrificeColor();
            GameState g = givePurchased(giveBonuses(base, 0, TokenSet.of(color, 3)), 0, card(106), color);
            g = showOrient(g, shrine);
            List<Card> owned = g.player(0).cardsOf(color);
            assertEquals(4, owned.size());
            List<Integer> plain = owned.stream().filter(c -> c.bonus() != null).map(Card::id).toList();

            assertIllegal(g, new BuyCard(shrine.id()));
            assertIllegal(g, new BuyCard(shrine.id(), Purchase.NONE.withSacrifice(plain.subList(0, 2))));
            for (List<Integer> option : Purchases.sacrificeOptions(g.player(0), shrine)) {
                assertTrue(option.contains(106), "the copy goes first: " + option);
            }
            GameState after = Rules.afterAction(g, new BuyCard(shrine.id(),
                    Purchase.NONE.withSacrifice(List.of(106, plain.getFirst()))));
            assertEquals(2, after.player(0).cardsOf(color).size());
            assertTrue(ids(after.player(0).purchased()).contains(shrine.id()));
            assertEquals(g.player(0).tokens(), after.player(0).tokens(), "no tokens are spent");

            GameState poor = giveBonuses(showOrient(base, shrine), 0, TokenSet.of(color, 1));
            assertFalse(Rules.canAfford(poor.player(0), shrine));
        }

        @Test
        void orientDecksCanBeReservedBlind() {
            Card top = base.orientDeck(1).getFirst();
            GameState after = Rules.afterAction(base, new ReserveFromDeck(1, true, 0));
            Reservation r = after.player(0).reserved().getLast();
            assertEquals(top, r.card());
            assertTrue(r.blind());
            assertEquals(base.orientDeck(1).size() - 1, after.orientDeck(1).size());
            assertIllegal(newGame(2), new ReserveFromDeck(1, true, 0));
        }

        @Test
        void legalActionsOfferTheOrientCards() {
            Card shown = base.orientDisplay(2).getFirst();
            List<Action> actions = Rules.legalActions(base);
            assertTrue(actions.contains(new ReserveCard(shown.id())));
            assertTrue(actions.contains(new ReserveFromDeck(3, true, 0)));
        }
    }

    @Nested
    class Cities {

        /** Delhi: 12 prestige, four sapphire and four emerald bonuses. */
        private final City delhi = CardLibrary.city(3).orElseThrow();

        private GameState withDelhiOnly() {
            return edit(newGame(2, Expansion.CITIES), d -> {
                d.cities.clear();
                d.cities.add(delhi);
            });
        }

        @Test
        void citiesNeedPrestigeBonusesAndSometimesASameColourSet() {
            City venice = CardLibrary.city(1).orElseThrow(); // 13 prestige, 4 white and 4 of another colour
            assertTrue(venice.isFulfilledBy(13, TokenSet.of(4, 0, 0, 4, 0)));
            assertFalse(venice.isFulfilledBy(12, TokenSet.of(4, 0, 0, 4, 0)));
            assertFalse(venice.isFulfilledBy(13, TokenSet.of(8, 0, 0, 0, 0)), "the set is of another colour");
            assertFalse(venice.isFulfilledBy(13, TokenSet.of(4, 3, 3, 3, 3)));
            assertTrue(delhi.isFulfilledBy(12, TokenSet.of(0, 4, 4)));
            assertFalse(delhi.isFulfilledBy(20, TokenSet.of(0, 4, 3)));
        }

        @Test
        void fulfillingACityEndsTheGameAtTheEndOfTheRound() {
            GameState g = addPoints(giveBonuses(withDelhiOnly(), 0, TokenSet.of(0, 4, 4)), 0, 12);
            g = addPoints(g, 1, 20);
            assertTrue(g.fulfilsCity(0));
            assertFalse(g.fulfilsCity(1));
            assertTrue(g.player(1).points() > g.player(0).points());

            GameState next = Rules.apply(g, Turn.of(TAKE_THREE));
            assertTrue(next.isFinalRound());
            assertFalse(next.isGameOver());
            GameState end = Rules.apply(next, Turn.of(new TakeGems(TokenSet.of(0, 0, 1, 1, 1))));
            assertTrue(end.isGameOver());
            assertEquals(List.of(0), end.winners(), "only players who fulfil a city can win");
        }

        @Test
        void prestigeAloneDoesNotEndTheGame() {
            GameState g = addPoints(withDelhiOnly(), 0, 20);
            assertFalse(g.fulfilsCity(0));
            assertFalse(Rules.apply(g, Turn.of(TAKE_THREE)).isFinalRound());
        }
    }

    @Nested
    class TradingPosts {

        private final GameState base = newGame(2, Expansion.TRADING_POSTS);

        @Test
        void aPostIsGainedOnceItsBonusesAreOwned() {
            GameState g = giveBonuses(base, 0, TokenSet.of(2));
            assertEquals(List.of(TradingPost.MARKET), Rules.eligiblePosts(g));
            GameState after = Rules.apply(g, Turn.of(TAKE_THREE));
            assertEquals(Set.of(TradingPost.MARKET), after.player(0).posts());
            assertTrue(Rules.eligiblePosts(setCurrent(after, 0)).isEmpty(), "each post is gained once");
            assertTrue(Rules.eligiblePosts(giveBonuses(newGame(2), 0, TokenSet.of(2))).isEmpty(), "module off");
        }

        @Test
        void oneOfSeveralPostsIsChosenEachTurn() {
            GameState g = giveBonuses(base, 0, TokenSet.of(2, 0, 0, 0, 3));
            assertEquals(List.of(TradingPost.SCOUTS, TradingPost.MARKET), Rules.eligiblePosts(g));
            GameState after = Rules.apply(g, new Turn(TAKE_THREE, null, TokenSet.EMPTY, Turn.NO_PATRON, TradingPost.SCOUTS));
            assertEquals(Set.of(TradingPost.SCOUTS), after.player(0).posts());
            assertIllegal(g, new Turn(TAKE_THREE, null, TokenSet.EMPTY, Turn.NO_PATRON, TradingPost.EMBASSY));
        }

        @Test
        void theMarketAddsAGemOfAnotherColourToAPair() {
            GameState g = givePost(base, 0, TradingPost.MARKET);
            assertIllegal(g, new TakeGems(TokenSet.of(Gem.RED, 2)));
            assertIllegal(g, new TakeGems(TokenSet.of(Gem.RED, 2), Gem.RED));
            assertIllegal(g, new TakeGems(TokenSet.of(1, 1, 1), Gem.RED));
            GameState after = Rules.afterAction(g, new TakeGems(TokenSet.of(Gem.RED, 2), Gem.BLUE));
            assertEquals(TokenSet.of(Gem.RED, 2).plus(Gem.BLUE, 1), after.player(0).tokens());
            assertIllegal(base, new TakeGems(TokenSet.of(Gem.RED, 2), Gem.BLUE));
        }

        @Test
        void theCountingHouseGivesAGemAfterEachPurchase() {
            Card target = CardLibrary.tier(1).getFirst();
            GameState g = setTokens(showCard(givePost(base, 0, TradingPost.COUNTING_HOUSE), target), 0, target.cost());
            assertIllegal(g, new BuyCard(target.id()));
            GameState after = Rules.afterAction(g, new BuyCard(target.id(), Purchase.NONE.withPostGem(Gem.GREEN)));
            assertEquals(TokenSet.of(Gem.GREEN, 1), after.player(0).tokens());
            assertIllegal(g, new BuyCard(target.id(), Purchase.NONE.withPostGem(Gem.GOLD)));
            Rules.afterAction(g, Purchases.complete(g, target.id(), false, List.of(), Purchases.FIRST));
            assertIllegal(setTokens(showCard(base, target), 0, target.cost()),
                    new BuyCard(target.id(), Purchase.NONE.withPostGem(Gem.GREEN)));
        }

        @Test
        void scoutsDrawTwoCardsAndKeepOne() {
            GameState g = givePost(base, 0, TradingPost.SCOUTS);
            Card first = g.deck(2).get(0);
            Card second = g.deck(2).get(1);
            GameState after = Rules.afterAction(g, new ReserveFromDeck(2, false, 1));
            assertEquals(second, after.player(0).reserved().getLast().card());
            assertEquals(first, after.deck(2).getLast(), "the other card goes under the deck");
            assertEquals(g.deck(2).size() - 1, after.deck(2).size());
            assertIllegal(g, new ReserveFromDeck(2, false, 2));
            assertIllegal(base, new ReserveFromDeck(2, false, 1));
        }

        @Test
        void theMintMakesEachGoldWorthTwoGemsOfAColour() {
            Card target = CardLibrary.tier(1).stream().filter(c -> c.cost().max() >= 2).findFirst().orElseThrow();
            Gem pair = Gem.COLORS.stream().filter(gem -> target.cost().get(gem) >= 2).findFirst().orElseThrow();
            TokenSet tokens = target.cost().plus(pair, -2).with(Gem.GOLD, 1);
            GameState plain = setTokens(showCard(base, target), 0, tokens);
            assertTrue(Rules.payment(plain.player(0), target).isEmpty());
            GameState g = givePost(plain, 0, TradingPost.MINT);
            assertEquals(1, Rules.payment(g.player(0), target).orElseThrow().get(Gem.GOLD));
            GameState after = Rules.afterAction(g, new BuyCard(target.id()));
            assertEquals(TokenSet.EMPTY, after.player(0).tokens());
        }

        @Test
        void theEmbassyScoresAPointPerPost() {
            GameState g = givePost(givePost(base, 0, TradingPost.EMBASSY), 0, TradingPost.MARKET);
            assertEquals(2, g.player(0).points());
            assertEquals(0, givePost(base, 0, TradingPost.MARKET).player(0).points());
        }
    }

    @Nested
    class Strongholds {

        private final GameState base = newGame(2, Expansion.STRONGHOLDS);
        private final Card target = CardLibrary.tier(1).getFirst();
        private final GameState buyer = setTokens(showCard(base, target), 0, target.cost());
        private final int elsewhere = buyer.display(2).getFirst().id();

        @Test
        void aPurchasePlacesAStronghold() {
            assertIllegal(buyer, new BuyCard(target.id()));
            assertIllegal(buyer, new BuyCard(target.id(), Purchase.NONE.withStronghold(new StrongholdMove.Place(target.id()))));
            GameState after = Rules.afterAction(buyer,
                    new BuyCard(target.id(), Purchase.NONE.withStronghold(new StrongholdMove.Place(elsewhere))));
            assertEquals(new Garrison(0, 1), after.garrison(elsewhere).orElseThrow());
            assertEquals(Rules.STRONGHOLDS - 1, after.strongholdsInSupply(0));
            assertIllegal(setTokens(showCard(newGame(2), target), 0, target.cost()),
                    new BuyCard(target.id(), Purchase.NONE.withStronghold(new StrongholdMove.Place(elsewhere))));
        }

        @Test
        void opposingStrongholdsProtectACard() {
            GameState g = garrison(buyer, target.id(), 1, 1);
            assertTrue(Rules.isBlocked(g, 0, target.id()));
            assertIllegal(g, new ReserveCard(target.id()));
            assertIllegal(g, new BuyCard(target.id(), Purchase.NONE.withStronghold(new StrongholdMove.Place(elsewhere))));
            assertTrue(Rules.legalActions(g).stream().noneMatch(a -> a instanceof ReserveCard r && r.cardId() == target.id()
                    || a instanceof BuyCard b && b.cardId() == target.id()));
            Rules.afterAction(setCurrent(g, 1), new ReserveCard(target.id()));
        }

        @Test
        void aLoneOpposingStrongholdCanBeRemoved() {
            GameState g = garrison(buyer, elsewhere, 1, 1);
            StrongholdMove remove = new StrongholdMove.Remove(elsewhere);
            GameState after = Rules.afterAction(g, new BuyCard(target.id(), Purchase.NONE.withStronghold(remove)));
            assertTrue(after.garrison(elsewhere).isEmpty());
            GameState stacked = garrison(buyer, elsewhere, 1, 2);
            assertFalse(Rules.strongholdOptions(stacked, 0, Set.of(target.id())).contains(remove));
            assertIllegal(stacked, new BuyCard(target.id(), Purchase.NONE.withStronghold(remove)));
        }

        @Test
        void takingACardReturnsItsOwnStrongholds() {
            GameState g = garrison(buyer, target.id(), 0, 2);
            GameState after = Rules.afterAction(g,
                    new BuyCard(target.id(), Purchase.NONE.withStronghold(new StrongholdMove.Place(elsewhere))));
            assertTrue(after.garrison(target.id()).isEmpty());
            assertEquals(Rules.STRONGHOLDS - 1, after.strongholdsInSupply(0));
        }

        @Test
        void threeStrongholdsLetTheirOwnerConquerAfterTheAction() {
            GameState g = garrison(buyer, target.id(), 0, Rules.STRONGHOLDS);
            GameState acted = Rules.afterAction(g, TAKE_THREE);
            assertEquals(target, Rules.conquestTarget(acted).orElseThrow());
            BuyCard conquest = Purchases.complete(acted, target.id(), true, List.of(), Purchases.FIRST);
            GameState after = Rules.apply(g, new Turn(TAKE_THREE, conquest, TokenSet.EMPTY, Turn.NO_PATRON, null));
            assertTrue(ids(after.player(0).purchased()).contains(target.id()));
            assertTrue(after.garrison(target.id()).isEmpty());
            assertEquals(Rules.STRONGHOLDS - 1, after.strongholdsInSupply(0), "one is placed again after the purchase");

            GameState two = garrison(buyer, target.id(), 0, 2);
            assertTrue(Rules.conquestTarget(Rules.afterAction(two, TAKE_THREE)).isEmpty());
            assertIllegal(two, new Turn(TAKE_THREE, conquest, TokenSet.EMPTY, Turn.NO_PATRON, null));
        }
    }
}
