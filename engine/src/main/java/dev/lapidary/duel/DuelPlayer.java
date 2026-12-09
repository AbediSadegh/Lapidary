package dev.lapidary.duel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * One duellist's tableau.
 *
 * @param jokerColors colours copied by the player's jokers, by card id
 */
public record DuelPlayer(String name, Tokens tokens, List<DuelCard> cards, Map<Integer, Token> jokerColors,
                         List<Reserved> reserved, List<Royal> royals, List<Counterfeiter> counterfeiters,
                         int privileges) {

    /** A reserved card; {@code blind} when it was drawn face-down from a deck. */
    public record Reserved(DuelCard card, boolean blind) {
    }

    public DuelPlayer {
        Objects.requireNonNull(name);
        Objects.requireNonNull(tokens);
        cards = List.copyOf(cards);
        jokerColors = Map.copyOf(jokerColors);
        reserved = List.copyOf(reserved);
        royals = List.copyOf(royals);
        counterfeiters = List.copyOf(counterfeiters);
    }

    static DuelPlayer fresh(String name) {
        return new DuelPlayer(name, Tokens.EMPTY, List.of(), Map.of(), List.of(), List.of(), List.of(), 0);
    }

    /** The colour a card counts as, or {@code null} for colourless cards. */
    public Token colorOf(DuelCard card) {
        return card.color() != null ? card.color() : jokerColors.get(card.id());
    }

    public Tokens bonuses() {
        Tokens b = Tokens.EMPTY;
        for (DuelCard c : cards) {
            Token color = colorOf(c);
            if (color != null) {
                b = b.plus(color, c.bonus());
            }
        }
        return b;
    }

    public int points() {
        return cards.stream().mapToInt(DuelCard::points).sum() + royals.stream().mapToInt(Royal::points).sum();
    }

    public int crowns() {
        return cards.stream().mapToInt(DuelCard::crowns).sum()
                + 2 * (int) counterfeiters.stream().filter(c -> c.power() == Counterfeiter.Power.CROWNS).count();
    }

    /** Prestige points on cards of one colour; jokers count with the colour they copy. */
    public int pointsOf(Token color) {
        return cards.stream().filter(c -> colorOf(c) == color).mapToInt(DuelCard::points).sum();
    }

    public int bestColorPoints() {
        return Token.COLORS.stream().mapToInt(this::pointsOf).max().orElse(0);
    }

    public boolean hasRoyal(Royal.Power power) {
        return royals.stream().anyMatch(r -> r.power() == power);
    }

    public List<Counterfeiter> counterfeiters(Counterfeiter.Power power) {
        return counterfeiters.stream().filter(c -> c.power() == power).toList();
    }

    public boolean has(Counterfeiter.Power power) {
        return counterfeiters.stream().anyMatch(c -> c.power() == power);
    }

    public Optional<Reserved> reservation(int cardId) {
        return reserved.stream().filter(r -> r.card().id() == cardId).findFirst();
    }

    DuelPlayer withTokens(Tokens t) {
        return new DuelPlayer(name, t, cards, jokerColors, reserved, royals, counterfeiters, privileges);
    }

    DuelPlayer withPrivileges(int n) {
        return new DuelPlayer(name, tokens, cards, jokerColors, reserved, royals, counterfeiters, n);
    }

    DuelPlayer withCard(DuelCard card, Token jokerColor) {
        List<DuelCard> c = new ArrayList<>(cards);
        c.add(card);
        Map<Integer, Token> j = new HashMap<>(jokerColors);
        if (jokerColor != null) {
            j.put(card.id(), jokerColor);
        }
        List<Reserved> r = new ArrayList<>(reserved);
        r.removeIf(x -> x.card().id() == card.id());
        return new DuelPlayer(name, tokens, c, j, r, royals, counterfeiters, privileges);
    }

    DuelPlayer withReserved(DuelCard card, boolean blind) {
        List<Reserved> r = new ArrayList<>(reserved);
        r.add(new Reserved(card, blind));
        return new DuelPlayer(name, tokens, cards, jokerColors, r, royals, counterfeiters, privileges);
    }

    DuelPlayer withRoyal(Royal royal) {
        List<Royal> r = new ArrayList<>(royals);
        r.add(royal);
        return new DuelPlayer(name, tokens, cards, jokerColors, reserved, r, counterfeiters, privileges);
    }

    DuelPlayer withCounterfeiter(Counterfeiter cf) {
        List<Counterfeiter> c = new ArrayList<>(counterfeiters);
        c.add(cf);
        return new DuelPlayer(name, tokens, cards, jokerColors, reserved, royals, c, privileges);
    }
}
