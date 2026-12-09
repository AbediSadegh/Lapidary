package dev.lapidary.core;

import java.util.Objects;

/**
 * A development card: bought with gems, it grants a permanent discount ({@link #bonus}) and
 * possibly prestige points. Orient cards ({@link #kind} other than standard) add an effect.
 *
 * @param id             unique id: 1..90 for the base game, 101..130 for the Orient
 * @param tier           1, 2 or 3
 * @param bonus          the coloured gem this card produces; {@code null} when the card has no
 *                       fixed colour (see {@link CardKind#hasFixedColor()})
 * @param points         prestige points
 * @param cost           coloured gem cost (never contains gold); empty for sacrifice cards
 * @param name           flavour name shown on the card
 * @param kind           the card's effect
 * @param sacrificeColor for {@link CardKind#SACRIFICE} cards, the colour of the cards discarded
 *                       to buy it; {@code null} otherwise
 */
public record Card(int id, int tier, Gem bonus, int points, TokenSet cost, String name,
                   CardKind kind, Gem sacrificeColor) {

    public Card {
        if (tier < 1 || tier > 3) {
            throw new IllegalArgumentException("tier must be 1..3: " + tier);
        }
        Objects.requireNonNull(cost);
        Objects.requireNonNull(name);
        Objects.requireNonNull(kind);
        if (kind.hasFixedColor() != (bonus != null) || (bonus != null && !bonus.isColor())
                || cost.get(Gem.GOLD) != 0 || !cost.isNonNegative()
                || (kind == CardKind.SACRIFICE) != (sacrificeColor != null)
                || (sacrificeColor != null && (!sacrificeColor.isColor() || !cost.isEmpty()))) {
            throw new IllegalArgumentException("invalid card " + id);
        }
    }

    /** A standard card. */
    public Card(int id, int tier, Gem bonus, int points, TokenSet cost, String name) {
        this(id, tier, bonus, points, cost, name, CardKind.STANDARD, null);
    }

    /** Whether the card belongs to the Orient module. */
    public boolean isOrient() {
        return kind != CardKind.STANDARD;
    }
}
