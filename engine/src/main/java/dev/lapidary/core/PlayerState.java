package dev.lapidary.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Immutable snapshot of one player's tableau.
 *
 * @param associations colours copied by the player's Orient cards that have no colour of their
 *                     own, by card id
 * @param posts        trading posts the player owns
 */
public record PlayerState(
        String name,
        TokenSet tokens,
        List<Card> purchased,
        List<Reservation> reserved,
        List<Patron> patrons,
        Map<Integer, Gem> associations,
        Set<TradingPost> posts) {

    public PlayerState {
        Objects.requireNonNull(name);
        Objects.requireNonNull(tokens);
        purchased = List.copyOf(purchased);
        reserved = List.copyOf(reserved);
        patrons = List.copyOf(patrons);
        associations = Map.copyOf(associations);
        EnumSet<TradingPost> copy = EnumSet.noneOf(TradingPost.class);
        copy.addAll(posts);
        posts = Collections.unmodifiableSet(copy);
    }

    public PlayerState(String name, TokenSet tokens, List<Card> purchased, List<Reservation> reserved,
                       List<Patron> patrons) {
        this(name, tokens, purchased, reserved, patrons, Map.of(), Set.of());
    }

    public static PlayerState fresh(String name) {
        return new PlayerState(name, TokenSet.EMPTY, List.of(), List.of(), List.of());
    }

    /** The colour a purchased card counts as: its own, the one it copies, or {@code null}. */
    public Gem colorOf(Card card) {
        return card.bonus() != null ? card.bonus() : associations.get(card.id());
    }

    /** Permanent discounts from purchased cards. */
    public TokenSet bonuses() {
        TokenSet bonuses = TokenSet.EMPTY;
        for (Card card : purchased) {
            Gem color = colorOf(card);
            if (color != null) {
                bonuses = bonuses.plus(color, card.kind().bonusCount());
            }
        }
        return bonuses;
    }

    /** Purchased cards that count as the given colour. */
    public List<Card> cardsOf(Gem color) {
        return purchased.stream().filter(c -> colorOf(c) == color).toList();
    }

    public int points() {
        return purchased.stream().mapToInt(Card::points).sum()
                + patrons.stream().mapToInt(Patron::points).sum()
                + (posts.contains(TradingPost.EMBASSY) ? posts.size() : 0);
    }

    public Optional<Reservation> reservation(int cardId) {
        return reserved.stream().filter(r -> r.card().id() == cardId).findFirst();
    }

    public boolean has(TradingPost post) {
        return posts.contains(post);
    }

    PlayerState withTokens(TokenSet newTokens) {
        return new PlayerState(name, newTokens, purchased, reserved, patrons, associations, posts);
    }

    PlayerState withPurchase(Card card) {
        return withPurchase(card, null);
    }

    /** Adds a card, copying {@code association} when the card has no colour of its own. */
    PlayerState withPurchase(Card card, Gem association) {
        List<Card> cards = new ArrayList<>(purchased);
        cards.add(card);
        List<Reservation> hand = new ArrayList<>(reserved);
        hand.removeIf(r -> r.card().id() == card.id());
        Map<Integer, Gem> copied = new HashMap<>(associations);
        if (association != null) {
            copied.put(card.id(), association);
        }
        return new PlayerState(name, tokens, cards, hand, patrons, copied, posts);
    }

    /** Removes purchased cards from the game (Orient effects). */
    PlayerState withoutCards(Collection<Integer> cardIds) {
        List<Card> cards = new ArrayList<>(purchased);
        cards.removeIf(c -> cardIds.contains(c.id()));
        Map<Integer, Gem> copied = new HashMap<>(associations);
        copied.keySet().removeAll(cardIds);
        return new PlayerState(name, tokens, cards, reserved, patrons, copied, posts);
    }

    PlayerState withReservation(Reservation reservation) {
        List<Reservation> hand = new ArrayList<>(reserved);
        hand.add(reservation);
        return new PlayerState(name, tokens, purchased, hand, patrons, associations, posts);
    }

    PlayerState withPatron(Patron patron) {
        List<Patron> visitors = new ArrayList<>(patrons);
        visitors.add(patron);
        return new PlayerState(name, tokens, purchased, reserved, visitors, associations, posts);
    }

    PlayerState withPost(TradingPost post) {
        EnumSet<TradingPost> owned = EnumSet.noneOf(TradingPost.class);
        owned.addAll(posts);
        owned.add(post);
        return new PlayerState(name, tokens, purchased, reserved, patrons, associations, owned);
    }
}
