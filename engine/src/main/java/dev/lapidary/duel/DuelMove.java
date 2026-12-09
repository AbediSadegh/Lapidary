package dev.lapidary.duel;

import java.util.List;
import java.util.Objects;

/** One decision of the current duellist. A turn is made of several moves. */
public sealed interface DuelMove {

    /** Optional action: return {@code count} privileges and take that many tokens (one more with a Forged Charter). */
    record UsePrivileges(int count, List<Integer> cells) implements DuelMove {
        public UsePrivileges {
            cells = List.copyOf(cells);
        }
    }

    /** Optional action: refill the board from the bag; the opponent takes a privilege. */
    record Replenish() implements DuelMove {
    }

    /** Mandatory action: take up to three adjacent tokens in a line. */
    record TakeTokens(List<Integer> cells) implements DuelMove {
        public TakeTokens {
            cells = List.copyOf(cells);
        }
    }

    /** Mandatory action: take a gold token and reserve one card (two with a Fence). */
    record Reserve(int goldCell, List<Target> targets) implements DuelMove {
        public Reserve {
            targets = List.copyOf(targets);
        }
    }

    /** Mandatory action: buy a jewel card from the pyramid or the reserve. */
    record Buy(int cardId, Tokens payment, Token jokerColor) implements DuelMove {
        public Buy {
            Objects.requireNonNull(payment);
        }
    }

    /** Mandatory action (Counterfeiters): buy a face-up counterfeiter. */
    record BuyCounterfeiter(int counterfeiterId, Tokens payment) implements DuelMove {
        public BuyCounterfeiter {
            Objects.requireNonNull(payment);
        }
    }

    /** Only when no mandatory action is possible and the board cannot be refilled. */
    record Pass() implements DuelMove {
    }

    /** Answers a pending effect that takes tokens from the board. */
    record PickCells(List<Integer> cells) implements DuelMove {
        public PickCells {
            cells = List.copyOf(cells);
        }
    }

    /** Answers a pending steal. */
    record Steal(Token token) implements DuelMove {
        public Steal {
            Objects.requireNonNull(token);
        }
    }

    /** Answers a pending royal. */
    record ChooseRoyal(int royalId) implements DuelMove {
    }

    /** Answers a pending reservation or counterfeiter take. */
    record ChooseTarget(Target target) implements DuelMove {
        public ChooseTarget {
            Objects.requireNonNull(target);
        }
    }

    /** End of turn (Counterfeiters): glassware and a privilege for another turn. */
    record ActivateExtraTurn(int counterfeiterId) implements DuelMove {
    }

    /** End of turn (Counterfeiters): glassware and a privilege to take an opponent's token. */
    record ActivateSteal(int counterfeiterId, Token token) implements DuelMove {
        public ActivateSteal {
            Objects.requireNonNull(token);
        }
    }

    /** End of turn (Counterfeiters): glassware for a royal. */
    record ActivateBribe(int counterfeiterId, int royalId) implements DuelMove {
    }

    /**
     * End of turn (Counterfeiters): two glassware to look at the top cards of a deck and reserve
     * the one at {@code keep}; the others go to the bottom, in reverse order when {@code swap}.
     */
    record ActivateDig(int counterfeiterId, int level, int keep, boolean swap) implements DuelMove {
    }

    /** Ends the turn once nothing else is wanted. */
    record EndTurn() implements DuelMove {
    }

    /** Returns tokens above the limit to the bag. */
    record Discard(Tokens tokens) implements DuelMove {
        public Discard {
            Objects.requireNonNull(tokens);
        }
    }

    /** What a reservation or a counterfeiter take refers to. */
    sealed interface Target {
        record PyramidCard(int cardId) implements Target {
        }

        record Deck(int level) implements Target {
        }

        record Market(int counterfeiterId) implements Target {
        }

        record MarketDeck() implements Target {
        }
    }
}
