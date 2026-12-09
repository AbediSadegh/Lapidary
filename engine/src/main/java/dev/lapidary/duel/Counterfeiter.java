package dev.lapidary.duel;

import java.util.Objects;

/**
 * A counterfeiter card (Counterfeiters module): bought with tokens, always including glassware,
 * it grants a power. Each card's power can be used once per turn.
 *
 * @param color for {@link Power#DISCOUNT_COLOR}, the colour it discounts; {@code null} otherwise
 */
public record Counterfeiter(int id, Power power, Token color, Tokens cost, String name) {

    /** The thirteen counterfeiter powers. */
    public enum Power {
        DISCOUNT_COLOR(true, "When buying, spend up to 2 glassware: each lowers the shown colour's cost by 2."),
        DISCOUNT_ANY(true, "When buying, spend up to 2 glassware: each lowers any colour's cost by 1."),
        DISCOUNT_THREE(true, "When buying, spend 2 glassware to lower one colour's cost by 3."),
        DISCOUNT_PEARL(true, "When buying, spend 1 glassware to lower the pearl cost by 1."),
        DOUBLE_PRIVILEGE(false, "Your first privilege each turn takes 2 tokens instead of 1."),
        EXTRA_TURN(false, "End of turn: spend 1 glassware and return a privilege to play again."),
        STEAL(false, "End of turn: spend 1 glassware and return a privilege to take 1 token from your opponent."),
        BRIBE(false, "End of turn: spend 1 glassware, plus 1 per royal you own, to take a royal."),
        GLASS_FREE(false, "Your glassware does not count against the 10-token limit."),
        CROWNS(false, "Gives you 2 crowns at once."),
        LARGE_RESERVE(false, "You may hold 5 reserved cards, and reserve 2 cards with one gold."),
        DIG(false, "End of turn: spend 2 glassware to look at the top 3 cards of a deck and reserve 1."),
        MATCH_BONUS(false, "A card's 'take a matching token' gives 2 matching tokens or any 1 token instead.");

        private final boolean discount;
        private final String text;

        Power(boolean discount, String text) {
            this.discount = discount;
            this.text = text;
        }

        /** Whether the power lowers the cost of purchases. */
        public boolean isDiscount() {
            return discount;
        }

        public String text() {
            return text;
        }
    }

    public Counterfeiter {
        Objects.requireNonNull(power);
        Objects.requireNonNull(cost);
        Objects.requireNonNull(name);
        if ((power == Power.DISCOUNT_COLOR) != (color != null) || (color != null && !color.isColor())
                || cost.get(Token.GLASS) < 1 || cost.get(Token.GOLD) != 0) {
            throw new IllegalArgumentException("invalid counterfeiter " + id);
        }
    }
}
