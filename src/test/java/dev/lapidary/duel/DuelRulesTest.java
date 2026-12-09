package dev.lapidary.duel;

import dev.lapidary.core.IllegalMoveException;
import dev.lapidary.duel.DuelMove.ActivateBribe;
import dev.lapidary.duel.DuelMove.ActivateDig;
import dev.lapidary.duel.DuelMove.ActivateExtraTurn;
import dev.lapidary.duel.DuelMove.ActivateSteal;
import dev.lapidary.duel.DuelMove.Buy;
import dev.lapidary.duel.DuelMove.BuyCounterfeiter;
import dev.lapidary.duel.DuelMove.ChooseRoyal;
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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DuelRulesTest {

    /** A full board with no three identical tokens in a line and no gold in the first row. */
    private static final String BOARD = "wbgrk" + "pgkbo" + "rwbgk" + "ogrpw" + "kbowr";

    // ---------------------------------------------------------------- helpers

    private static DuelState game(boolean counterfeiters) {
        return DuelState.newGame(List.of("Ada", "Bo"), 11, counterfeiters);
    }

    private static DuelState edit(DuelState s, Consumer<DuelState.Draft> change) {
        DuelState.Draft d = s.draft();
        change.accept(d);
        return d.freeze();
    }

    /** Ada to play, no privileges handed out yet, the given board and an empty bag. */
    private static DuelState fresh(boolean counterfeiters, String board) {
        return edit(game(counterfeiters), d -> {
            d.currentPlayer = 0;
            d.players.replaceAll(p -> p.withPrivileges(0));
            d.bag = Tokens.EMPTY;
            for (int i = 0; i < DuelState.CELLS; i++) {
                char c = board.charAt(i);
                d.board.set(i, c == '.' ? null : Token.fromCode(c));
            }
        });
    }

    private static DuelState fresh() {
        return fresh(false, BOARD);
    }

    private static DuelCard named(String name) {
        return DuelLibrary.cards().stream().filter(c -> c.name().equals(name)).findFirst().orElseThrow();
    }

    private static Counterfeiter forger(Counterfeiter.Power power) {
        return DuelLibrary.counterfeiters().stream().filter(c -> c.power() == power).findFirst().orElseThrow();
    }

    /** Shows a card in slot 0 of its pyramid row. */
    private static DuelState show(DuelState s, DuelCard card) {
        return edit(s, d -> {
            d.decks.forEach(deck -> deck.removeIf(c -> c.id() == card.id()));
            d.pyramid.forEach(row -> row.replaceAll(c -> c != null && c.id() == card.id() ? null : c));
            d.pyramid.get(card.level() - 1).set(0, card);
        });
    }

    private static DuelState tokens(DuelState s, int seat, Tokens tokens) {
        return edit(s, d -> d.players.set(seat, d.players.get(seat).withTokens(tokens)));
    }

    private static DuelState privileges(DuelState s, int seat, int n) {
        return edit(s, d -> d.players.set(seat, d.players.get(seat).withPrivileges(n)));
    }

    private static DuelState own(DuelState s, int seat, DuelCard card) {
        return edit(s, d -> d.players.set(seat, d.players.get(seat).withCard(card, card.isJoker() ? Token.RED : null)));
    }

    private static DuelState own(DuelState s, int seat, Counterfeiter cf) {
        return edit(s, d -> d.players.set(seat, d.players.get(seat).withCounterfeiter(cf)));
    }

    private static DuelState apply(DuelState s, DuelMove... moves) {
        for (DuelMove m : moves) {
            s = DuelRules.apply(s, m);
        }
        return s;
    }

    private static void assertIllegal(DuelState s, DuelMove move) {
        assertThrows(IllegalMoveException.class, () -> DuelRules.apply(s, move), move::toString);
    }

    private static Buy buy(DuelCard card, Tokens payment) {
        return new Buy(card.id(), payment, null);
    }

    // ---------------------------------------------------------------- tests

    @Nested
    class Setup {

        @Test
        void theBoardStartsFullWithEveryToken() {
            DuelState s = game(false);
            assertTrue(s.board().stream().allMatch(t -> t != null));
            assertEquals(0, s.bag().total());
            for (Token color : Token.COLORS) {
                assertEquals(4, s.board().stream().filter(t -> t == color).count());
            }
            assertEquals(2, s.board().stream().filter(t -> t == Token.PEARL).count());
            assertEquals(3, s.board().stream().filter(t -> t == Token.GOLD).count());
            assertEquals(List.of(5, 4, 3), List.of(s.pyramid(1).size(), s.pyramid(2).size(), s.pyramid(3).size()));
            assertEquals(DuelLibrary.LEVEL_ONE_SIZE - 5, s.deck(1).size());
            assertEquals(DuelLibrary.baseRoyals(), s.royals());
            assertEquals(1, s.player(1 - s.currentPlayer()).privileges(), "the second player starts with a privilege");
            assertEquals(0, s.current().privileges());
            assertEquals(2, s.tablePrivileges());
        }

        @Test
        void theCounterfeitersAddGlasswareRoyalsAndAMarket() {
            DuelState s = game(true);
            assertEquals(4, s.bag().total(), "29 tokens, 25 spaces");
            assertEquals(4, s.board().stream().filter(t -> t == Token.GLASS).count() + s.bag().get(Token.GLASS));
            assertEquals(DuelState.ROYALS_SHOWN, s.royals().size());
            assertEquals(DuelLibrary.allRoyals().size() - DuelState.ROYALS_SHOWN, s.royalDeck().size());
            assertEquals(DuelState.MARKET_SIZE, s.market().size());
            assertEquals(DuelLibrary.counterfeiters().size() - DuelState.MARKET_SIZE, s.marketDeck().size());
        }

        @Test
        void theBoardFillsInASpiralFromTheCentre() {
            assertEquals(List.of(12, 13, 18, 17, 16, 11, 6, 7, 8, 9), DuelState.SPIRAL.subList(0, 10));
            assertEquals(DuelState.CELLS, new HashSet<>(DuelState.SPIRAL).size());
        }

        @Test
        void theLibraryHasTheRightCounts() {
            assertEquals(DuelLibrary.LEVEL_ONE_SIZE, DuelLibrary.level(1).size());
            assertEquals(DuelLibrary.LEVEL_TWO_SIZE, DuelLibrary.level(2).size());
            assertEquals(DuelLibrary.LEVEL_THREE_SIZE, DuelLibrary.level(3).size());
            assertEquals(DuelLibrary.cards().size(), DuelLibrary.cards().stream().map(DuelCard::id).distinct().count());
            assertEquals(12, DuelLibrary.allRoyals().size());
            assertEquals(17, DuelLibrary.counterfeiters().size());
            assertTrue(DuelLibrary.counterfeiters().stream().allMatch(c -> c.cost().get(Token.GLASS) >= 1));
        }

        @Test
        void aDuelIsForTwo() {
            assertThrows(IllegalArgumentException.class, () -> DuelState.newGame(List.of("A", "B", "C"), 1, false));
        }
    }

    @Nested
    class TakingTokens {

        @Test
        void linesAreAdjacentAndStraight() {
            assertTrue(DuelRules.isLine(List.of(0, 1, 2)));
            assertTrue(DuelRules.isLine(List.of(2, 1, 0)));
            assertTrue(DuelRules.isLine(List.of(0, 6, 12)));
            assertTrue(DuelRules.isLine(List.of(2, 6, 10)));
            assertTrue(DuelRules.isLine(List.of(7, 12)));
            assertTrue(DuelRules.isLine(List.of(24)));
            assertFalse(DuelRules.isLine(List.of(0, 2)));
            assertFalse(DuelRules.isLine(List.of(4, 5)), "rows do not wrap");
            assertFalse(DuelRules.isLine(List.of(0, 1, 2, 3)));
            assertFalse(DuelRules.isLine(List.of(0, 1, 7)));
            assertFalse(DuelRules.isLine(List.of()));
            assertFalse(DuelRules.isLine(List.of(3, 3)));
        }

        @Test
        void takingALineEndsTheTurn() {
            DuelState s = apply(fresh(), new TakeTokens(List.of(0, 1, 2)));
            assertEquals(Tokens.of(1, 1, 1), s.player(0).tokens());
            assertEquals(1, s.currentPlayer());
            assertEquals(1, s.turns());
            assertEquals(0, s.player(1).privileges());
            assertNull(s.cell(0));
        }

        @Test
        void threeIdenticalOrTwoPearlsGiveTheOpponentAPrivilege() {
            DuelState same = apply(fresh(false, "rrr.." + BOARD.substring(5)), new TakeTokens(List.of(0, 1, 2)));
            assertEquals(1, same.player(1).privileges());
            DuelState pearls = apply(fresh(false, "pp..." + BOARD.substring(5)), new TakeTokens(List.of(0, 1)));
            assertEquals(1, pearls.player(1).privileges());
        }

        @Test
        void goldAndGapsCannotBeTaken() {
            assertIllegal(fresh(), new TakeTokens(List.of(9)));
            assertIllegal(fresh(), new TakeTokens(List.of(8, 9)));
            assertIllegal(fresh(false, "w.g.." + BOARD.substring(5)), new TakeTokens(List.of(0, 1, 2)));
            assertTrue(DuelRules.lines(fresh()).stream().noneMatch(l -> l.contains(9)));
        }

        @Test
        void aPlayerAboveTenTokensReturnsTheExcess() {
            DuelState s = apply(tokens(fresh(), 0, Tokens.of(2, 2, 2, 2, 2)), new TakeTokens(List.of(0, 1, 2)));
            assertEquals(DuelState.Phase.DISCARD, s.phase());
            assertEquals(0, s.currentPlayer());
            assertIllegal(s, new Discard(Tokens.of(1, 1)));
            assertIllegal(s, new Discard(Tokens.of(Token.GOLD, 3)));
            DuelState after = apply(s, new Discard(Tokens.of(3)));
            assertEquals(10, after.player(0).tokens().total());
            assertEquals(Tokens.of(3), after.bag());
            assertEquals(1, after.currentPlayer());
        }
    }

    @Nested
    class OptionalActions {

        @Test
        void privilegesTakeAnyNonGoldTokensBeforeTheMainAction() {
            DuelState s = privileges(fresh(), 0, 2);
            assertIllegal(s, new UsePrivileges(2, List.of(9, 0)));
            assertIllegal(s, new UsePrivileges(3, List.of(0, 1, 2)));
            assertIllegal(s, new UsePrivileges(2, List.of(0)));
            DuelState used = apply(s, new UsePrivileges(2, List.of(0, 24)));
            assertEquals(0, used.player(0).privileges());
            assertEquals(Tokens.of(Token.WHITE, 1).plus(Token.RED, 1), used.player(0).tokens());
            assertEquals(0, used.currentPlayer(), "still Ada's turn");
            assertEquals(3, used.tablePrivileges());
            assertFalse(DuelRules.canUsePrivileges(privileges(used, 0, 1)), "once per turn");
        }

        @Test
        void replenishingGivesTheOpponentAPrivilegeAndComesAfterPrivileges() {
            DuelState s = edit(privileges(fresh(false, "....." + BOARD.substring(5)), 0, 1),
                    d -> d.bag = Tokens.of(1, 1, 1, 1, 1));
            DuelState refilled = apply(s, new Replenish());
            assertTrue(refilled.board().stream().allMatch(t -> t != null));
            assertEquals(0, refilled.bag().total());
            assertEquals(1, refilled.player(1).privileges());
            assertIllegal(refilled, new Replenish());
            assertIllegal(refilled, new UsePrivileges(1, List.of(0)));
            assertEquals(apply(s, new Replenish()).board(), refilled.board(), "refills are reproducible");
        }

        @Test
        void aPlayerWithNoActionMustReplenishOrElsePass() {
            DuelState empty = edit(fresh(false, ".".repeat(DuelState.CELLS)), d -> d.bag = Tokens.of(4, 4, 4, 4, 4, 2, 3));
            assertTrue(DuelRules.mustReplenish(empty));
            assertIllegal(empty, new Pass());
            DuelState refilled = apply(empty, new Replenish());
            assertFalse(DuelRules.lines(refilled).isEmpty());

            DuelState stuck = fresh(false, ".".repeat(DuelState.CELLS));
            assertTrue(DuelRules.canPass(stuck));
            assertEquals(1, apply(stuck, new Pass()).currentPlayer());
            assertIllegal(fresh(), new Pass());
        }

        @Test
        void aPrivilegeComesFromTheOpponentWhenNoneIsLeft() {
            DuelState s = privileges(privileges(fresh(false, "rrr.." + BOARD.substring(5)), 0, 2), 1, 1);
            DuelState after = apply(s, new TakeTokens(List.of(0, 1, 2)));
            assertEquals(1, after.player(0).privileges());
            assertEquals(2, after.player(1).privileges());
            DuelState full = privileges(fresh(false, "rrr.." + BOARD.substring(5)), 1, 3);
            assertEquals(3, apply(full, new TakeTokens(List.of(0, 1, 2))).player(1).privileges());
        }
    }

    @Nested
    class Cards {

        @Test
        void reservingTakesAGoldAndRefillsThePyramid() {
            DuelState s = fresh();
            DuelCard card = s.pyramid(2).get(1);
            DuelCard next = s.deck(2).getFirst();
            assertIllegal(s, new Reserve(0, List.of(new Target.PyramidCard(card.id()))));
            DuelState after = apply(s, new Reserve(9, List.of(new Target.PyramidCard(card.id()))));
            assertEquals(1, after.player(0).tokens().get(Token.GOLD));
            assertEquals(new DuelPlayer.Reserved(card, false), after.player(0).reserved().getFirst());
            assertEquals(next, after.pyramid(2).get(1));
            assertNull(after.cell(9));

            DuelState blind = apply(s, new Reserve(9, List.of(new Target.Deck(3))));
            assertTrue(blind.player(0).reserved().getFirst().blind());
            assertEquals(s.deck(3).size() - 1, blind.deck(3).size());
            assertIllegal(s, new Reserve(9, List.of(new Target.Deck(1), new Target.Deck(2))));
        }

        @Test
        void atMostThreeCardsAreReserved() {
            DuelState s = edit(fresh(), d -> {
                for (int i = 0; i < DuelRules.MAX_RESERVED; i++) {
                    d.players.set(0, d.players.get(0).withReserved(d.decks.get(0).removeFirst(), true));
                }
            });
            assertFalse(DuelRules.canReserve(s));
            assertIllegal(s, new Reserve(9, List.of(new Target.Deck(1))));
        }

        @Test
        void buyingPaysIntoTheBagAndGivesTheBonus() {
            DuelCard ring = named("Onyx Ring");
            DuelState s = tokens(show(fresh(), ring), 0, ring.cost());
            assertEquals(List.of(ring.cost()), DuelRules.paymentOptions(s.player(0), ring.cost()));
            assertIllegal(s, buy(ring, ring.cost().plus(Token.WHITE, 1)));
            DuelState after = apply(s, buy(ring, ring.cost()));
            assertEquals(List.of(ring), after.player(0).cards());
            assertEquals(1, after.player(0).bonuses().get(Token.BLACK));
            assertEquals(ring.cost(), after.bag());
            assertEquals(1, after.currentPlayer());
        }

        @Test
        void bonusesDiscountAndGoldReplacesAnyGem() {
            DuelCard ring = named("Onyx Ring"); // two diamonds and a sapphire
            DuelState s = own(show(fresh(), ring), 0, named("Diamond Ring"));
            s = tokens(s, 0, Tokens.of(Token.GOLD, 2));
            Tokens pay = DuelRules.paymentOptions(s.player(0), ring.cost()).getFirst();
            assertEquals(Tokens.of(Token.GOLD, 2), pay);
            apply(s, buy(ring, pay));
        }

        @Test
        void jokersTakeTheColourOfABonusTheBuyerOwns() {
            DuelCard joker = named("Prism Brooch");
            DuelState poor = tokens(show(fresh(), joker), 0, joker.cost());
            assertFalse(DuelRules.canBuy(poor.player(0), joker));
            assertIllegal(poor, new Buy(joker.id(), joker.cost(), Token.RED));

            DuelState s = own(poor, 0, named("Ruby Ring"));
            assertEquals(List.of(Token.RED), DuelRules.jokerColors(s.player(0)));
            assertIllegal(s, new Buy(joker.id(), joker.cost(), null));
            assertIllegal(s, new Buy(joker.id(), joker.cost(), Token.BLUE));
            DuelState after = apply(s, new Buy(joker.id(), joker.cost(), Token.RED));
            assertEquals(2, after.player(0).bonuses().get(Token.RED));
            assertEquals(Token.RED, after.player(0).colorOf(joker));
            assertEquals(joker.points(), after.player(0).pointsOf(Token.RED));
        }

        @Test
        void extraTurnCardsLetThePlayerGoAgain() {
            DuelCard clasp = named("Sapphire Clasp");
            assertEquals(Ability.EXTRA_TURN, clasp.ability());
            DuelState after = apply(tokens(show(fresh(), clasp), 0, clasp.cost()), buy(clasp, clasp.cost()));
            assertEquals(0, after.currentPlayer());
            assertEquals(1, after.turns());
            assertEquals(DuelState.Phase.MAIN, after.phase());
        }

        @Test
        void privilegeCardsGiveAPrivilege() {
            DuelCard clasp = named("Diamond Clasp");
            assertEquals(Ability.PRIVILEGE, clasp.ability());
            DuelState after = apply(tokens(show(fresh(), clasp), 0, clasp.cost()), buy(clasp, clasp.cost()));
            assertEquals(1, after.player(0).privileges());
        }

        @Test
        void stealCardsTakeANonGoldTokenFromTheOpponent() {
            DuelCard clasp = named("Emerald Clasp");
            assertEquals(Ability.STEAL, clasp.ability());
            DuelState s = tokens(tokens(show(fresh(), clasp), 0, clasp.cost()), 1, Tokens.of(Token.RED, 1).plus(Token.GOLD, 1));
            DuelState pending = apply(s, buy(clasp, clasp.cost()));
            assertEquals(Pending.Kind.STEAL, pending.nextPending().orElseThrow().kind());
            assertEquals(0, pending.currentPlayer());
            assertIllegal(pending, new Steal(Token.GOLD));
            assertIllegal(pending, new Steal(Token.BLUE));
            DuelState after = apply(pending, new Steal(Token.RED));
            assertEquals(1, after.player(0).tokens().get(Token.RED));
            assertEquals(Tokens.of(Token.GOLD, 1), after.player(1).tokens());
            assertEquals(1, after.currentPlayer());

            DuelState onlyGold = tokens(s, 1, Tokens.of(Token.GOLD, 2));
            assertEquals(1, apply(onlyGold, buy(clasp, clasp.cost())).currentPlayer(), "nothing to steal: skipped");
        }

        @Test
        void tokenCardsTakeAMatchingTokenFromTheBoard() {
            DuelCard bead = named("Diamond Bead");
            assertEquals(Ability.TAKE_TOKEN, bead.ability());
            DuelState s = tokens(show(fresh(), bead), 0, bead.cost());
            DuelState pending = apply(s, buy(bead, bead.cost()));
            assertEquals(new Pending(Pending.Kind.TAKE_MATCHING, Token.WHITE), pending.nextPending().orElseThrow());
            assertIllegal(pending, new PickCells(List.of(1)));
            assertIllegal(pending, new PickCells(List.of(0, 11)));
            DuelState after = apply(pending, new PickCells(List.of(11)));
            assertEquals(1, after.player(0).tokens().get(Token.WHITE));

            DuelState noWhite = tokens(show(fresh(false, BOARD.replace('w', '.')), bead), 0, bead.cost());
            assertEquals(1, apply(noWhite, buy(bead, bead.cost())).currentPlayer());
        }

        @Test
        void crownsCallRoyalsAtThreeAndSix() {
            DuelState s = own(own(fresh(), 0, named("Diamond Cameo")), 0, named("Sapphire Cameo"));
            DuelCard cameo = named("Emerald Cameo");
            s = tokens(show(s, cameo), 0, cameo.cost());
            DuelState pending = apply(s, buy(cameo, DuelRules.paymentOptions(s.player(0), cameo.cost()).getFirst()));
            assertEquals(Pending.Kind.ROYAL, pending.nextPending().orElseThrow().kind());
            assertIllegal(pending, new ChooseRoyal(99));
            DuelState after = apply(pending, new ChooseRoyal(1));
            assertEquals(3, after.player(0).points());
            assertEquals(3, after.royals().size());
            assertEquals(1, after.currentPlayer());

            DuelState prince = apply(pending, new ChooseRoyal(3));
            assertEquals(0, prince.currentPlayer(), "Prince Tamsin grants another turn");
            DuelState king = apply(pending, new ChooseRoyal(2));
            assertEquals(1, king.player(0).privileges());
        }
    }

    @Nested
    class Victory {

        private DuelState win(String... names) {
            DuelState s = fresh();
            for (String name : names) {
                s = own(s, 0, named(name));
            }
            return apply(s, new TakeTokens(List.of(0)));
        }

        @Test
        void twentyPrestigePointsWin() {
            DuelState s = win("Diamond Sceptre", "Sapphire Sceptre", "Emerald Sceptre", "Ruby Sceptre", "Onyx Sceptre");
            assertTrue(s.isGameOver());
            assertEquals(0, s.winner());
            assertEquals("20 prestige points", DuelRules.victory(s.player(0)).orElseThrow());
            assertIllegal(s, new TakeTokens(List.of(1)));
        }

        @Test
        void tenCrownsWin() {
            DuelState s = win("Diamond Tiara", "Sapphire Tiara", "Emerald Tiara", "Ruby Tiara", "Onyx Tiara");
            assertEquals(0, s.winner());
            assertEquals("10 crowns", DuelRules.victory(s.player(0)).orElseThrow());
        }

        @Test
        void tenPointsOfOneColourWin() {
            DuelState s = win("Diamond Sceptre", "Diamond Tiara", "Diamond Pendant", "Diamond Diadem");
            assertEquals(0, s.winner());
            assertEquals("10 points on Diamond cards", DuelRules.victory(s.player(0)).orElseThrow());
            assertFalse(win("Diamond Sceptre", "Diamond Tiara", "Diamond Diadem").isGameOver());
        }
    }

    @Nested
    class Counterfeiters {

        @Test
        void pastesPayForTwoGemsOfTheirColourWithOneGlassware() {
            DuelCard ring = named("Onyx Ring"); // two diamonds and a sapphire
            Counterfeiter paste = DuelLibrary.counterfeiter(1).orElseThrow();
            assertEquals(Token.WHITE, paste.color());
            DuelState s = tokens(show(fresh(true, BOARD), ring), 0, Tokens.of(Token.BLUE, 1).plus(Token.GLASS, 1));
            assertFalse(DuelRules.canBuy(s.player(0), ring));
            s = own(s, 0, paste);
            Tokens pay = Tokens.of(Token.BLUE, 1).plus(Token.GLASS, 1);
            assertTrue(DuelRules.payments(s.player(0), ring.cost()).contains(pay));
            DuelState after = apply(s, buy(ring, pay));
            assertEquals(Tokens.EMPTY, after.player(0).tokens());
        }

        @Test
        void counterfeitersAreBoughtFromTheMarket() {
            DuelState s = fresh(true, BOARD);
            Counterfeiter cf = s.market().getFirst();
            Counterfeiter next = s.marketDeck().getFirst();
            s = tokens(s, 0, cf.cost());
            DuelState after = apply(s, new BuyCounterfeiter(cf.id(), cf.cost()));
            assertEquals(List.of(cf), after.player(0).counterfeiters());
            assertEquals(next, after.market().getFirst());
            assertEquals(cf.cost(), after.bag());
            assertIllegal(tokens(fresh(), 0, cf.cost()), new BuyCounterfeiter(cf.id(), cf.cost()));
        }

        @Test
        void theGlassHoarderKeepsGlasswareOutOfTheLimit() {
            DuelState s = tokens(fresh(true, BOARD), 0, Tokens.of(2, 2, 2, 1, 0, 0, 0, 3));
            DuelState over = apply(s, new TakeTokens(List.of(0, 1, 2)));
            assertEquals(DuelState.Phase.DISCARD, over.phase());
            DuelState hoarder = apply(own(s, 0, forger(Counterfeiter.Power.GLASS_FREE)), new TakeTokens(List.of(0, 1, 2)));
            assertEquals(1, hoarder.currentPlayer());
        }

        @Test
        void theFenceReservesTwoCardsAndHoldsFive() {
            DuelState s = own(fresh(true, BOARD), 0, forger(Counterfeiter.Power.LARGE_RESERVE));
            assertEquals(DuelRules.LARGE_RESERVED, DuelRules.reserveLimit(s.player(0)));
            DuelState after = apply(s, new Reserve(9, List.of(new Target.Deck(1), new Target.Deck(2))));
            assertEquals(2, after.player(0).reserved().size());
        }

        @Test
        void theHourglassSmithBuysAnotherTurnAtTheEnd() {
            Counterfeiter smith = forger(Counterfeiter.Power.EXTRA_TURN);
            DuelState s = privileges(tokens(own(fresh(true, BOARD), 0, smith), 0, Tokens.of(Token.GLASS, 1)), 0, 1);
            DuelState end = apply(s, new TakeTokens(List.of(0)));
            assertEquals(DuelState.Phase.END, end.phase());
            assertEquals(List.of(smith), DuelRules.activatable(end));
            DuelState again = apply(end, new ActivateExtraTurn(smith.id()));
            assertEquals(0, again.currentPlayer());
            assertEquals(0, again.player(0).privileges());
            assertEquals(0, again.player(0).tokens().get(Token.GLASS));
            assertEquals(1, apply(end, new EndTurn()).currentPlayer());

            DuelState broke = privileges(own(fresh(true, BOARD), 0, smith), 0, 1);
            assertEquals(1, apply(broke, new TakeTokens(List.of(0))).currentPlayer(), "no glassware: nothing to decide");
        }

        @Test
        void thePickpocketStealsForAPrivilegeAndAGlassware() {
            Counterfeiter pickpocket = forger(Counterfeiter.Power.STEAL);
            DuelState s = privileges(tokens(own(fresh(true, BOARD), 0, pickpocket), 0, Tokens.of(Token.GLASS, 1)), 0, 1);
            s = tokens(s, 1, Tokens.of(Token.PEARL, 1));
            DuelState end = apply(s, new TakeTokens(List.of(0)));
            assertIllegal(end, new ActivateSteal(pickpocket.id(), Token.RED));
            DuelState after = apply(end, new ActivateSteal(pickpocket.id(), Token.PEARL));
            assertEquals(1, after.player(0).tokens().get(Token.PEARL));
            assertEquals(1, after.currentPlayer());
        }

        @Test
        void theCourtBriberBuysARoyalWithGlassware() {
            Counterfeiter briber = forger(Counterfeiter.Power.BRIBE);
            DuelState s = tokens(own(fresh(true, BOARD), 0, briber), 0, Tokens.of(Token.GLASS, 1));
            s = edit(s, d -> {
                d.royals.clear();
                d.royals.addAll(DuelLibrary.allRoyals().subList(0, 4));
                d.royalDeck.clear();
                d.royalDeck.addAll(DuelLibrary.allRoyals().subList(4, 12));
            });
            DuelState end = apply(s, new TakeTokens(List.of(0)));
            DuelState after = apply(end, new ActivateBribe(briber.id(), 1));
            assertEquals(List.of(DuelLibrary.royal(1).orElseThrow()), after.player(0).royals());
            assertEquals(4, after.royals().size(), "the royal is replaced");
            assertEquals(DuelLibrary.royal(5).orElseThrow(), after.royals().getFirst());
            assertEquals(7, after.royalDeck().size());
        }

        @Test
        void theArchivistDigsThroughADeck() {
            Counterfeiter archivist = forger(Counterfeiter.Power.DIG);
            DuelState s = tokens(own(fresh(true, BOARD), 0, archivist), 0, Tokens.of(Token.GLASS, 1).plus(Token.GOLD, 1));
            DuelState end = apply(s, new TakeTokens(List.of(0)));
            List<DuelCard> top = end.deck(2).subList(0, 3);
            DuelState kept = apply(end, new ActivateDig(archivist.id(), 2, 2, false));
            assertEquals(new DuelPlayer.Reserved(top.get(2), true), kept.player(0).reserved().getFirst());
            List<DuelCard> deck = kept.deck(2);
            assertEquals(List.of(top.get(0), top.get(1)), deck.subList(deck.size() - 2, deck.size()));
            List<DuelCard> swapped = apply(end, new ActivateDig(archivist.id(), 2, 2, true)).deck(2);
            assertEquals(List.of(top.get(1), top.get(0)), swapped.subList(swapped.size() - 2, swapped.size()));
            assertIllegal(end, new ActivateDig(archivist.id(), 2, 3, false));
        }

        @Test
        void theGemSwapperWidensMatchingTakes() {
            DuelCard bead = named("Diamond Bead");
            DuelState s = tokens(show(fresh(true, BOARD), bead), 0, bead.cost());
            DuelState plain = apply(s, buy(bead, bead.cost()));
            assertIllegal(plain, new PickCells(List.of(11, 19)));
            DuelState swapper = apply(own(s, 0, forger(Counterfeiter.Power.MATCH_BONUS)), buy(bead, bead.cost()));
            assertEquals(2, apply(swapper, new PickCells(List.of(11, 19))).player(0).tokens().get(Token.WHITE));
            assertEquals(1, apply(swapper, new PickCells(List.of(1))).player(0).tokens().get(Token.BLUE));
        }

        @Test
        void theForgedCharterAddsATokenToAPrivilege() {
            DuelState s = privileges(own(fresh(true, BOARD), 0, forger(Counterfeiter.Power.DOUBLE_PRIVILEGE)), 0, 1);
            DuelState after = apply(s, new UsePrivileges(1, List.of(0, 1)));
            assertEquals(2, after.player(0).tokens().total());
            assertIllegal(privileges(fresh(true, BOARD), 0, 1), new UsePrivileges(1, List.of(0, 1)));
        }

        @Test
        void theFalseCrownCountsTwoCrowns() {
            Counterfeiter crown = forger(Counterfeiter.Power.CROWNS);
            DuelState s = edit(own(fresh(true, BOARD), 0, named("Diamond Cameo")), d -> {
                d.marketDeck.remove(crown);
                if (!d.market.contains(crown)) {
                    d.market.set(0, crown);
                }
            });
            s = tokens(s, 0, crown.cost());
            DuelState after = apply(s, new BuyCounterfeiter(crown.id(), crown.cost()));
            assertEquals(3, after.player(0).crowns());
            assertEquals(Pending.Kind.ROYAL, after.nextPending().orElseThrow().kind());
        }

        @Test
        void counterfeitRoyalsChangeTheRules() {
            DuelState s = edit(fresh(true, BOARD), d -> {
                d.royals.clear();
                d.royals.addAll(DuelLibrary.allRoyals().subList(4, 8));
            });
            s = own(own(own(s, 0, named("Diamond Cameo")), 0, named("Sapphire Cameo")), 0, named("Emerald Cameo"));
            DuelState pending = edit(s, d -> d.pending.add(Pending.of(Pending.Kind.ROYAL)));

            DuelState saffron = apply(pending, new ChooseRoyal(6));
            assertEquals(Pending.Kind.TAKE_GOLD, saffron.nextPending().orElseThrow().kind());
            assertEquals(1, apply(saffron, new PickCells(List.of(9))).player(0).tokens().get(Token.GOLD));

            DuelState kiyo = apply(pending, new ChooseRoyal(7));
            DuelState nine = own(own(own(kiyo, 0, named("Diamond Sceptre")), 0, named("Diamond Tiara")), 0, named("Diamond Diadem"));
            assertTrue(DuelRules.wins(nine.player(0)), "nine points of one colour suffice");
        }

        @Test
        void randomEffectsDependOnlyOnTheState() {
            DuelState s = edit(fresh(true, "....." + BOARD.substring(5)), d -> d.bag = Tokens.of(1, 1, 1, 1, 1, 0, 0, 1));
            DuelState a = apply(s, new Replenish());
            assertEquals(a.board(), apply(s, new Replenish()).board());
            boolean differs = false;
            for (long r = 1; r <= 10 && !differs; r++) {
                differs = !apply(s.withRandomness(r), new Replenish()).board().equals(a.board());
            }
            assertTrue(differs, "other dice, other refills");
        }
    }
}
