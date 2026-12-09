package dev.lapidary.core;

/**
 * A card held in a player's hand.
 *
 * @param blind true when it was taken face-down from a deck, so opponents may not see it
 */
public record Reservation(Card card, boolean blind) {
}
