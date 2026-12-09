package dev.lapidary.core;

import dev.lapidary.core.Action.BuyCard;
import dev.lapidary.core.Action.FreeTake;
import dev.lapidary.core.Action.Purchase;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Walks through the decisions a purchase needs in the expansions, in the order the rules
 * resolve them, asking a {@link Chooser} for each one that has several possible answers.
 */
public final class Purchases {

    /** Makes the decisions of a purchase. Every method receives at least one option. */
    public interface Chooser {
        /** The bonus colour a card without a colour of its own copies. */
        Gem association(Card card, List<Gem> options);

        /** The two cards discarded to pay for a sacrifice card. */
        List<Integer> sacrifice(Card card, List<List<Integer>> options);

        /** The card taken for free by {@code source}'s effect. */
        Card freeCard(Card source, List<Card> options);

        /** The gem taken with the Counting House. */
        Gem postGem(List<Gem> options);

        /** The stronghold decision. */
        StrongholdMove stronghold(List<StrongholdMove> options);
    }

    /** Always picks the first option. */
    public static final Chooser FIRST = new Chooser() {
        @Override
        public Gem association(Card card, List<Gem> options) {
            return options.getFirst();
        }

        @Override
        public List<Integer> sacrifice(Card card, List<List<Integer>> options) {
            return options.getFirst();
        }

        @Override
        public Card freeCard(Card source, List<Card> options) {
            return options.getFirst();
        }

        @Override
        public Gem postGem(List<Gem> options) {
            return options.getFirst();
        }

        @Override
        public StrongholdMove stronghold(List<StrongholdMove> options) {
            return options.getFirst();
        }
    };

    private Purchases() {
    }

    /** Where the card to buy is, from the current player's point of view. */
    public static Optional<Card> locate(GameState state, int cardId) {
        Optional<Card> reserved = state.current().reservation(cardId).map(Reservation::card);
        return reserved.isPresent() ? reserved : state.displayedCard(cardId);
    }

    /**
     * Builds a complete purchase of {@code cardId} for the current player.
     *
     * @param conquest  whether the card is conquered after the action (Strongholds)
     * @param goldCards Orient gold cards to discard; see {@link #fewestGoldCards}
     */
    public static BuyCard complete(GameState state, int cardId, boolean conquest, List<Integer> goldCards, Chooser chooser) {
        int seat = state.currentPlayer();
        PlayerState player = state.current();
        Card card = (conquest ? state.displayedCard(cardId) : locate(state, cardId))
                .orElseThrow(() -> new IllegalMoveException("That card is not available."));
        Purchase p = Purchase.NONE.withGoldCards(goldCards);
        Set<Integer> leaving = new HashSet<>();
        if (state.displayedCard(cardId).isPresent() && (conquest || player.reservation(cardId).isEmpty())) {
            leaving.add(cardId);
        }

        Gem association = null;
        if (card.kind().needsAssociation()) {
            List<Gem> options = associationOptions(player.bonuses());
            if (options.isEmpty()) {
                throw new IllegalMoveException(card.name() + " needs a card with a bonus to copy.");
            }
            association = options.size() == 1 ? options.getFirst() : chooser.association(card, options);
            p = p.withAssociation(association);
        }
        if (card.kind() == CardKind.SACRIFICE) {
            List<List<Integer>> options = sacrificeOptions(player, card);
            if (options.isEmpty()) {
                throw new IllegalMoveException("You do not have the cards " + card.name() + " costs.");
            }
            List<Integer> chosen = options.size() == 1 ? options.getFirst() : chooser.sacrifice(card, options);
            p = p.withSacrifice(chosen);
            player = player.withoutCards(chosen);
        }
        TokenSet pay = Rules.payment(player, card, Rules.VIRTUAL_GOLD * goldCards.size()).orElse(TokenSet.EMPTY);
        player = player.withoutCards(goldCards).withPurchase(card, association);

        FreeChain chain = freeChain(state, seat, card, player, leaving, chooser);
        p = p.withFree(chain.take());
        player = chain.player();

        if (player.has(TradingPost.COUNTING_HOUSE)) {
            TokenSet bank = state.bank().plus(pay);
            List<Gem> options = Gem.COLORS.stream().filter(g -> bank.get(g) > 0).toList();
            if (!options.isEmpty()) {
                p = p.withPostGem(options.size() == 1 ? options.getFirst() : chooser.postGem(options));
            }
        }
        List<StrongholdMove> options = Rules.strongholdOptions(state, seat, leaving);
        if (!options.isEmpty()) {
            p = p.withStronghold(options.size() == 1 ? options.getFirst() : chooser.stronghold(options));
        }
        return new BuyCard(cardId, p);
    }

    private record FreeChain(FreeTake take, PlayerState player) {
    }

    private static FreeChain freeChain(GameState state, int seat, Card source, PlayerState player,
                                       Set<Integer> leaving, Chooser chooser) {
        int tier = source.kind().freeTier();
        if (tier == 0) {
            return new FreeChain(null, player);
        }
        List<Card> options = freeOptions(state, seat, tier, leaving);
        if (options.isEmpty()) {
            return new FreeChain(null, player);
        }
        Card free = options.size() == 1 ? options.getFirst() : chooser.freeCard(source, options);
        leaving.add(free.id());
        Gem association = null;
        if (free.kind().needsAssociation()) {
            List<Gem> colors = associationOptions(player.bonuses());
            association = colors.size() == 1 ? colors.getFirst() : chooser.association(free, colors);
        }
        PlayerState after = player.withPurchase(free, association);
        FreeChain next = freeChain(state, seat, free, after, leaving, chooser);
        return new FreeChain(new FreeTake(free.id(), association, next.take()), next.player());
    }

    /** A card the player has bought. */
    public static Optional<Card> locateOwned(PlayerState player, int cardId) {
        return player.purchased().stream().filter(c -> c.id() == cardId).findFirst();
    }

    /** Colours with at least one bonus. */
    public static List<Gem> associationOptions(TokenSet bonuses) {
        return Gem.COLORS.stream().filter(g -> bonuses.get(g) > 0).toList();
    }

    /** Face-up cards of a tier the seat may take, ignoring those in {@code leaving}. */
    public static List<Card> freeOptions(GameState state, int seat, int tier, Set<Integer> leaving) {
        return state.faceUp(tier).stream()
                .filter(c -> !leaving.contains(c.id()) && !Rules.isBlocked(state, seat, c.id()))
                .toList();
    }

    /** Every allowed pair of cards to discard for a sacrifice card: copied colours go first. */
    public static List<List<Integer>> sacrificeOptions(PlayerState player, Card card) {
        List<Card> ofColor = player.cardsOf(card.sacrificeColor());
        List<Card> copies = ofColor.stream().filter(c -> c.bonus() == null).toList();
        List<Card> own = ofColor.stream().filter(c -> c.bonus() != null).toList();
        List<List<Integer>> options = new ArrayList<>();
        if (copies.size() >= 2) {
            for (int i = 0; i < copies.size(); i++) {
                for (int j = i + 1; j < copies.size(); j++) {
                    options.add(List.of(copies.get(i).id(), copies.get(j).id()));
                }
            }
        } else if (copies.size() == 1) {
            own.forEach(c -> options.add(List.of(copies.getFirst().id(), c.id())));
        } else {
            for (int i = 0; i < own.size(); i++) {
                for (int j = i + 1; j < own.size(); j++) {
                    options.add(List.of(own.get(i).id(), own.get(j).id()));
                }
            }
        }
        return options;
    }

    /**
     * The fewest Orient gold cards to discard so the player can afford the card, or empty when
     * none is needed; empty as well when even all of them would not do.
     */
    public static List<Integer> fewestGoldCards(PlayerState player, Card card) {
        List<Card> owned = Rules.goldCards(player, card);
        for (int k = 0; k <= owned.size(); k++) {
            if (Rules.payment(player, card, Rules.VIRTUAL_GOLD * k).isPresent()) {
                return owned.subList(0, k).stream().map(Card::id).toList();
            }
        }
        return List.of();
    }

    /** Whether the player could pay with Orient gold cards instead of some real gold. */
    public static int maxUsefulGoldCards(PlayerState player, Card card) {
        int pieces = Rules.goldPieces(player, card);
        int owned = Rules.goldCards(player, card).size();
        return Math.min(owned, (pieces + Rules.VIRTUAL_GOLD - 1) / Rules.VIRTUAL_GOLD);
    }
}
