package dev.lapidary.core;

import dev.lapidary.core.Action.BuyCard;
import dev.lapidary.core.Action.FreeTake;
import dev.lapidary.core.Action.Pass;
import dev.lapidary.core.Action.ReserveCard;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.Action.TakeGems;

import java.util.ArrayList;
import java.util.List;

/** Turns a resolved turn into log lines such as "Ada bought Ruby Atelier (2 pts)." */
public final class TurnDescriber {

    private TurnDescriber() {
    }

    /**
     * @param before the state the turn was played from
     * @param turn   the turn
     * @param after  the state after {@link Rules#apply}
     */
    public static List<String> describe(GameState before, Turn turn, GameState after) {
        int seat = before.currentPlayer();
        String name = before.player(seat).name();
        List<String> lines = new ArrayList<>();
        lines.add(name + " " + switch (turn.action()) {
            case TakeGems(TokenSet gems, Gem extra) -> "took " + (extra == null ? gems : gems.plus(extra, 1)).describe()
                    + (extra == null ? "." : " (Market).");
            case ReserveCard(int id) -> "reserved " + cardName(id) + goldNote(before, after, seat);
            case ReserveFromDeck(int tier, boolean orient, int keep) -> "reserved a face-down tier " + roman(tier)
                    + (orient ? " Orient" : "") + " card" + goldNote(before, after, seat);
            case BuyCard buy -> "bought " + cardName(buy.cardId()) + pointsNote(buy.cardId());
            case Pass() -> "had no legal action and passed.";
        });
        if (turn.action() instanceof BuyCard buy) {
            purchaseLines(name, buy, lines);
        }
        if (turn.conquest() != null) {
            lines.add(name + " conquered " + cardName(turn.conquest().cardId()) + pointsNote(turn.conquest().cardId()));
            purchaseLines(name, turn.conquest(), lines);
        }
        if (!turn.discards().isEmpty()) {
            lines.add(name + " returned " + turn.discards().describe() + ".");
        }
        List<Patron> newPatrons = after.player(seat).patrons();
        if (newPatrons.size() > before.player(seat).patrons().size()) {
            lines.add(newPatrons.getLast().name() + " visited " + name + " (+"
                    + newPatrons.getLast().points() + " pts).");
        }
        for (TradingPost post : after.player(seat).posts()) {
            if (!before.player(seat).has(post)) {
                lines.add(name + " opened the " + post.displayName() + " trading post.");
            }
        }
        if (after.isFinalRound() && !before.isFinalRound()) {
            lines.add(before.uses(Expansion.CITIES)
                    ? name + " fulfils a city: this is the final round."
                    : name + " reached " + Rules.WINNING_POINTS + " points: this is the final round.");
        }
        if (after.isGameOver()) {
            List<String> names = after.winners().stream().map(i -> after.player(i).name()).toList();
            lines.add("Game over. " + (names.size() == 1
                    ? names.getFirst() + " wins!"
                    : "Shared victory: " + String.join(", ", names) + "."));
        }
        return List.copyOf(lines);
    }

    private static void purchaseLines(String name, BuyCard buy, List<String> lines) {
        Action.Purchase p = buy.purchase();
        if (p.association() != null) {
            lines.add(cardName(buy.cardId()) + " copies " + p.association().displayName() + ".");
        }
        if (!p.sacrifice().isEmpty()) {
            lines.add(name + " discarded " + String.join(" and ", p.sacrifice().stream().map(TurnDescriber::cardName).toList())
                    + " to pay for it.");
        }
        if (!p.goldCards().isEmpty()) {
            lines.add(name + " spent " + String.join(" and ", p.goldCards().stream().map(TurnDescriber::cardName).toList())
                    + " as Orient gold.");
        }
        for (FreeTake take = p.free(); take != null; take = take.next()) {
            lines.add(name + " took " + cardName(take.cardId()) + " for free" + pointsNote(take.cardId()));
        }
        if (p.postGem() != null) {
            lines.add(name + " took 1 " + p.postGem().displayName() + " (Counting House).");
        }
        if (p.stronghold() != null) {
            lines.add(name + " " + switch (p.stronghold()) {
                case StrongholdMove.Place(int to) -> "placed a stronghold on " + cardName(to) + ".";
                case StrongholdMove.Move(int from, int to) -> "moved a stronghold from " + cardName(from)
                        + " to " + cardName(to) + ".";
                case StrongholdMove.Remove(int id) -> "removed an opposing stronghold from " + cardName(id) + ".";
            });
        }
    }

    public static String roman(int tier) {
        return switch (tier) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            default -> Integer.toString(tier);
        };
    }

    private static String cardName(int id) {
        return CardLibrary.card(id).map(Card::name).orElse("card #" + id);
    }

    private static String pointsNote(int id) {
        int points = CardLibrary.card(id).map(Card::points).orElse(0);
        return points > 0 ? " (" + points + " pts)." : ".";
    }

    private static String goldNote(GameState before, GameState after, int seat) {
        int gained = after.player(seat).tokens().get(Gem.GOLD) - before.player(seat).tokens().get(Gem.GOLD);
        return gained > 0 ? " and took a Gold." : ".";
    }
}
