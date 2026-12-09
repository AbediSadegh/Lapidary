package dev.lapidary.duel;

import java.util.Objects;

/**
 * A jewel card of the duel.
 *
 * @param color   the card's colour; {@code null} for jokers, which copy a colour, and for
 *                colourless cards
 * @param bonus   bonuses granted: 0, 1 or 2 (a joker grants 1 of the colour it copies)
 * @param crowns  crowns shown on the card
 * @param cost    gems and pearls; never gold or glassware
 */
public record DuelCard(int id, int level, Token color, int bonus, int points, int crowns,
                       Ability ability, Tokens cost, String name) {

    public DuelCard {
        Objects.requireNonNull(ability);
        Objects.requireNonNull(cost);
        Objects.requireNonNull(name);
        boolean joker = ability == Ability.JOKER;
        if (level < 1 || level > 3 || bonus < 0 || bonus > 2 || points < 0 || crowns < 0
                || (color != null && !color.isColor()) || (joker && (color != null || bonus != 1))
                || (!joker && (color == null) != (bonus == 0))
                || (ability == Ability.TAKE_TOKEN && color == null)
                || cost.get(Token.GOLD) != 0 || cost.get(Token.GLASS) != 0 || !cost.isNonNegative()) {
            throw new IllegalArgumentException("invalid duel card " + id);
        }
    }

    public boolean isJoker() {
        return ability == Ability.JOKER;
    }
}
