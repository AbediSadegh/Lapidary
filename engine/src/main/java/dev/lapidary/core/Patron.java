package dev.lapidary.core;

import java.util.Objects;

/**
 * A patron tile. A patron visits a player at the end of their turn when the player's card
 * bonuses meet the {@link #requirement}; the visit is worth {@link #points}.
 */
public record Patron(int id, int points, TokenSet requirement, String name) {

    public Patron {
        Objects.requireNonNull(requirement);
        Objects.requireNonNull(name);
    }

    public boolean isSatisfiedBy(TokenSet bonuses) {
        return bonuses.covers(requirement);
    }
}
