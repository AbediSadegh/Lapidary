package dev.lapidary.core;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Builds game positions for tests by editing a freshly dealt game. */
final class TestStates {

    static final long SEED = 42L;

    private TestStates() {
    }

    static GameState newGame(int players) {
        List<String> names = List.of("Ada", "Bo", "Cy", "Di").subList(0, players);
        return GameState.newGame(names, SEED);
    }

    static GameState newGame(int players, Expansion... expansions) {
        List<String> names = List.of("Ada", "Bo", "Cy", "Di").subList(0, players);
        return GameState.newGame(names, SEED, Set.of(expansions));
    }

    /** Puts an Orient card into Orient slot 0 of its tier, removing it from wherever it was. */
    static GameState showOrient(GameState state, Card card) {
        return edit(state, d -> {
            d.orientDecks.forEach(deck -> deck.removeIf(c -> c.id() == card.id()));
            d.orientDisplay.forEach(row -> row.replaceAll(c -> c != null && c.id() == card.id() ? null : c));
            d.orientDisplay.get(card.tier() - 1).set(0, card);
        });
    }

    /** Adds bought cards to a player as they are, with colour choices for copying cards. */
    static GameState givePurchased(GameState state, int seat, Card card, Gem association) {
        return edit(state, d -> d.players.set(seat, d.players.get(seat).withPurchase(card, association)));
    }

    static GameState givePost(GameState state, int seat, TradingPost post) {
        return edit(state, d -> d.players.set(seat, d.players.get(seat).withPost(post)));
    }

    static GameState garrison(GameState state, int cardId, int seat, int count) {
        return edit(state, d -> d.garrisons.put(cardId, new Garrison(seat, count)));
    }

    static GameState edit(GameState state, Consumer<GameState.Draft> change) {
        GameState.Draft d = state.draft();
        change.accept(d);
        return d.freeze();
    }

    static Card card(int id) {
        return CardLibrary.card(id).orElseThrow();
    }

    /** First card of a tier with the given bonus and points. */
    static Card find(int tier, Gem bonus, int points) {
        return CardLibrary.tier(tier).stream()
                .filter(c -> c.bonus() == bonus && c.points() == points)
                .findFirst().orElseThrow();
    }

    /** Puts a card into display slot 0 of its tier, removing it from wherever it was. */
    static GameState showCard(GameState state, Card card) {
        return edit(state, d -> {
            d.decks.forEach(deck -> deck.removeIf(c -> c.id() == card.id()));
            d.display.forEach(row -> row.replaceAll(c -> c != null && c.id() == card.id() ? null : c));
            d.display.get(card.tier() - 1).set(0, card);
        });
    }

    static GameState setTokens(GameState state, int seat, TokenSet tokens) {
        return edit(state, d -> d.players.set(seat, d.players.get(seat).withTokens(tokens)));
    }

    static GameState setBank(GameState state, TokenSet bank) {
        return edit(state, d -> d.bank = bank);
    }

    /** Gives a player purchased cards producing the given bonuses (cards are taken from tier I). */
    static GameState giveBonuses(GameState state, int seat, TokenSet bonuses) {
        return edit(state, d -> {
            PlayerState p = d.players.get(seat);
            for (Gem gem : Gem.COLORS) {
                List<Card> pool = CardLibrary.tier(1).stream().filter(c -> c.bonus() == gem).toList();
                for (int i = 0; i < bonuses.get(gem); i++) {
                    p = p.withPurchase(pool.get(i % pool.size()));
                }
            }
            d.players.set(seat, p);
        });
    }

    static GameState addPoints(GameState state, int seat, int points) {
        // Tier III cards worth 3..5 points, then tier I one-pointers for the rest.
        return edit(state, d -> {
            PlayerState p = d.players.get(seat);
            int remaining = points;
            for (Card c : CardLibrary.allCards()) {
                if (remaining == 0) {
                    break;
                }
                if (c.points() > 0 && c.points() <= remaining) {
                    p = p.withPurchase(c);
                    remaining -= c.points();
                }
            }
            d.players.set(seat, p);
        });
    }

    static GameState reserve(GameState state, int seat, Card card, boolean blind) {
        return edit(state, d -> d.players.set(seat, d.players.get(seat).withReservation(new Reservation(card, blind))));
    }

    static GameState setCurrent(GameState state, int seat) {
        return edit(state, d -> d.currentPlayer = seat);
    }
}
