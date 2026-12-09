package dev.lapidary.duel;

import dev.lapidary.duel.DuelMove.ActivateBribe;
import dev.lapidary.duel.DuelMove.ActivateDig;
import dev.lapidary.duel.DuelMove.ActivateExtraTurn;
import dev.lapidary.duel.DuelMove.ActivateSteal;
import dev.lapidary.duel.DuelMove.Buy;
import dev.lapidary.duel.DuelMove.BuyCounterfeiter;
import dev.lapidary.duel.DuelMove.ChooseRoyal;
import dev.lapidary.duel.DuelMove.ChooseTarget;
import dev.lapidary.duel.DuelMove.Discard;
import dev.lapidary.duel.DuelMove.Reserve;
import dev.lapidary.duel.DuelMove.Steal;
import dev.lapidary.duel.DuelMove.Target;
import dev.lapidary.duel.DuelMove.UsePrivileges;

import java.util.ArrayList;
import java.util.List;

/** Log lines for duel moves. */
public final class DuelDescriber {

    private DuelDescriber() {
    }

    public static List<String> describe(DuelState before, DuelMove move, DuelState after) {
        int seat = before.currentPlayer();
        String name = before.player(seat).name();
        String other = before.player(1 - seat).name();
        DuelPlayer me0 = before.player(seat);
        DuelPlayer me1 = after.player(seat);
        Tokens gained = me1.tokens().minus(me0.tokens());
        List<String> lines = new ArrayList<>();
        String line = switch (move) {
            case UsePrivileges(int count, List<Integer> cells) -> name + " used " + count + " privilege"
                    + (count == 1 ? "" : "s") + " for " + positive(gained) + ".";
            case DuelMove.Replenish() -> name + " refilled the board.";
            case DuelMove.TakeTokens t -> name + " took " + positive(gained) + ".";
            case Reserve(int gold, List<Target> targets) -> name + " took a gold and reserved "
                    + String.join(" and ", targets.stream().map(DuelDescriber::targetName).toList()) + ".";
            case Buy(int id, Tokens payment, Token joker) -> name + " bought " + cardName(id)
                    + points(DuelLibrary.card(id).map(DuelCard::points).orElse(0))
                    + (joker == null ? "" : " as " + joker.displayName()) + ".";
            case BuyCounterfeiter(int id, Tokens payment) -> name + " bought the counterfeiter "
                    + DuelLibrary.counterfeiter(id).map(Counterfeiter::name).orElse("#" + id) + ".";
            case DuelMove.Pass() -> name + " could not act and passed.";
            case DuelMove.PickCells p -> gained.isEmpty() ? name + " took nothing." : name + " took " + positive(gained) + ".";
            case Steal(Token token) -> name + " took 1 " + token.displayName() + " from " + other + ".";
            case ChooseRoyal(int id) -> royalLine(name, id);
            case ChooseTarget(Target t) -> t instanceof Target.Market || t instanceof Target.MarketDeck
                    ? name + " took a counterfeiter for free: "
                    + me1.counterfeiters().getLast().name() + "."
                    : name + " reserved " + targetName(t) + ".";
            case ActivateExtraTurn(int id) -> name + " bribed time itself: another turn follows.";
            case ActivateSteal(int id, Token token) -> name + " took 1 " + token.displayName() + " from " + other + ".";
            case ActivateBribe(int id, int royal) -> royalLine(name, royal) + " (bribed)";
            case ActivateDig(int id, int level, int keep, boolean swap) -> name + " searched the level "
                    + roman(level) + " deck and reserved a card.";
            case DuelMove.EndTurn() -> "";
            case Discard(Tokens tokens) -> name + " returned " + tokens.describe() + " to the bag.";
        };
        if (!line.isEmpty()) {
            lines.add(line);
        }
        DuelPlayer other0 = before.player(1 - seat);
        DuelPlayer other1 = after.player(1 - seat);
        if (other1.privileges() > other0.privileges()) {
            lines.add(other + " takes a privilege.");
        }
        if (me1.privileges() > me0.privileges() && !(move instanceof UsePrivileges)) {
            lines.add(name + " takes a privilege.");
        }
        if (after.isGameOver()) {
            lines.add("Game over. " + after.player(after.winner()).name() + " wins with "
                    + DuelRules.victory(after.player(after.winner())).orElse("a victory") + "!");
        } else if (after.turns() > before.turns() && after.currentPlayer() == seat) {
            lines.add(name + " plays again.");
        }
        return List.copyOf(lines);
    }

    private static String royalLine(String name, int id) {
        Royal r = DuelLibrary.royal(id).orElseThrow();
        return r.name() + " joins " + name + points(r.points()) + ".";
    }

    private static String targetName(Target t) {
        return switch (t) {
            case Target.PyramidCard(int id) -> cardName(id);
            case Target.Deck(int level) -> "a face-down level " + roman(level) + " card";
            case Target.Market(int id) -> DuelLibrary.counterfeiter(id).map(Counterfeiter::name).orElse("#" + id);
            case Target.MarketDeck() -> "the top counterfeiter";
        };
    }

    private static String cardName(int id) {
        return DuelLibrary.card(id).map(DuelCard::name).orElse("card #" + id);
    }

    private static String points(int points) {
        return points > 0 ? " (" + points + " pts)" : "";
    }

    private static String positive(Tokens t) {
        Tokens p = Tokens.EMPTY;
        for (Token token : Token.values()) {
            p = p.with(token, Math.max(0, t.get(token)));
        }
        return p.describe();
    }

    public static String roman(int level) {
        return switch (level) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            default -> Integer.toString(level);
        };
    }
}
