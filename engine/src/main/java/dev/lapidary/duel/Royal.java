package dev.lapidary.duel;

import java.util.Objects;

/** A royal card, taken on reaching 3 and 6 crowns (and, with Counterfeiters, by bribery). */
public record Royal(int id, int points, Power power, String name) {

    /** What a royal does when taken. */
    public enum Power {
        NONE(""),
        PRIVILEGE("Take 1 privilege."),
        EXTRA_TURN("Take another turn after this one."),
        STEAL("Take 1 non-gold token from your opponent."),
        RESERVE_ANY("Reserve a card from the pyramid or a deck without taking gold."),
        TAKE_GOLD("Take a gold token from the board, without reserving."),
        NINE_POINTS_COLOR("You win with 9 prestige points on cards of one colour."),
        NINE_CROWNS("You win with 9 crowns."),
        TAKE_COUNTERFEITER("Take a counterfeiter card for free."),
        TAKE_FOUR("Take up to 4 tokens of one kind from the board (not gold)."),
        TAKE_TWO_RANDOM("Take up to 2 random tokens from the bag."),
        TAKE_THREE("Take up to 3 tokens of your choice from the board (not gold).");

        private final String text;

        Power(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }
    }

    public Royal {
        Objects.requireNonNull(power);
        Objects.requireNonNull(name);
    }
}
