package dev.lapidary.core;

/**
 * Strongholds of one player standing on a face-up card (Strongholds module). Only one player's
 * strongholds can share a card.
 *
 * @param seat  the owner
 * @param count 1 to {@link Rules#STRONGHOLDS}
 */
public record Garrison(int seat, int count) {

    public Garrison {
        if (seat < 0 || count < 1 || count > Rules.STRONGHOLDS) {
            throw new IllegalArgumentException("invalid garrison " + seat + "x" + count);
        }
    }
}
