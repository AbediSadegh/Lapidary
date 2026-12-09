package dev.lapidary.core;

import java.util.List;
import java.util.Objects;

/** The main action a player performs on their turn. */
public sealed interface Action {

    /**
     * Take gem tokens from the bank: either up to three of different colours, or two of the same
     * colour from a pile holding at least four.
     *
     * @param extra with the Market trading post, the gem of another colour taken after two of
     *              the same colour; {@code null} otherwise
     */
    record TakeGems(TokenSet gems, Gem extra) implements Action {
        public TakeGems {
            Objects.requireNonNull(gems);
        }

        public TakeGems(TokenSet gems) {
            this(gems, null);
        }
    }

    /** Reserve a face-up card, taking a gold token if one is left. */
    record ReserveCard(int cardId) implements Action {
    }

    /**
     * Reserve the top card of a deck face-down, taking a gold token if one is left.
     *
     * @param orient whether the Orient deck of the tier is meant
     * @param keep   with the Scouts trading post, which of the two drawn cards to keep (0 or 1)
     */
    record ReserveFromDeck(int tier, boolean orient, int keep) implements Action {
        public ReserveFromDeck(int tier) {
            this(tier, false, 0);
        }
    }

    /** Buy a face-up card or a card from the player's own reserve. */
    record BuyCard(int cardId, Purchase purchase) implements Action {
        public BuyCard {
            Objects.requireNonNull(purchase);
        }

        public BuyCard(int cardId) {
            this(cardId, Purchase.NONE);
        }

        public BuyCard with(Purchase newPurchase) {
            return new BuyCard(cardId, newPurchase);
        }
    }

    /** Only allowed when no other action is possible. */
    record Pass() implements Action {
    }

    /**
     * The decisions that go with buying a card in the expansions. Each is {@code null} (or empty)
     * when it does not apply.
     *
     * @param association colour copied by a card that takes the colour of an owned bonus
     * @param sacrifice   ids of the cards discarded to pay for a sacrifice card
     * @param goldCards   ids of the player's Orient gold cards discarded for virtual gold
     * @param free        the card taken for free by the bought card's effect
     * @param stronghold  the stronghold decision (Strongholds module)
     * @param postGem     the gem taken with the Counting House trading post
     */
    record Purchase(Gem association, List<Integer> sacrifice, List<Integer> goldCards,
                    FreeTake free, StrongholdMove stronghold, Gem postGem) {

        public static final Purchase NONE = new Purchase(null, List.of(), List.of(), null, null, null);

        public Purchase {
            sacrifice = List.copyOf(sacrifice);
            goldCards = List.copyOf(goldCards);
        }

        public Purchase withAssociation(Gem gem) {
            return new Purchase(gem, sacrifice, goldCards, free, stronghold, postGem);
        }

        public Purchase withSacrifice(List<Integer> ids) {
            return new Purchase(association, ids, goldCards, free, stronghold, postGem);
        }

        public Purchase withGoldCards(List<Integer> ids) {
            return new Purchase(association, sacrifice, ids, free, stronghold, postGem);
        }

        public Purchase withFree(FreeTake take) {
            return new Purchase(association, sacrifice, goldCards, take, stronghold, postGem);
        }

        public Purchase withStronghold(StrongholdMove move) {
            return new Purchase(association, sacrifice, goldCards, free, move, postGem);
        }

        public Purchase withPostGem(Gem gem) {
            return new Purchase(association, sacrifice, goldCards, free, stronghold, gem);
        }
    }

    /**
     * A card taken for free by an Orient card's effect, with the decisions its own effect needs.
     *
     * @param association colour copied when the free card copies a colour
     * @param next        the card the free card takes in turn, if it has that effect
     */
    record FreeTake(int cardId, Gem association, FreeTake next) {
    }
}
