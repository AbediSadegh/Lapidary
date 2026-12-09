package dev.lapidary.core;

import java.util.Objects;

/**
 * One face of a city tile (Cities module). A player fulfils it with at least {@link #points}
 * prestige, the card bonuses in {@link #requirement}, and, when {@link #sameColor} is positive,
 * that many bonuses of one further colour not named in the requirement.
 */
public record City(int id, String name, int points, TokenSet requirement, int sameColor) {

    public City {
        Objects.requireNonNull(name);
        Objects.requireNonNull(requirement);
        if (points <= 0 || sameColor < 0 || requirement.get(Gem.GOLD) != 0 || !requirement.isNonNegative()) {
            throw new IllegalArgumentException("invalid city " + id);
        }
    }

    /** The tile this face is printed on; the two faces of a tile share it. */
    public int tile() {
        return (id + 1) / 2;
    }

    public boolean isFulfilledBy(int prestige, TokenSet bonuses) {
        if (prestige < points || !bonuses.covers(requirement)) {
            return false;
        }
        if (sameColor == 0) {
            return true;
        }
        for (Gem gem : Gem.COLORS) {
            if (requirement.get(gem) == 0 && bonuses.get(gem) >= sameColor) {
                return true;
            }
        }
        return false;
    }
}
