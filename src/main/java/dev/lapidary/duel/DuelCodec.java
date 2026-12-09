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
import dev.lapidary.duel.DuelMove.EndTurn;
import dev.lapidary.duel.DuelMove.Pass;
import dev.lapidary.duel.DuelMove.PickCells;
import dev.lapidary.duel.DuelMove.Replenish;
import dev.lapidary.duel.DuelMove.Reserve;
import dev.lapidary.duel.DuelMove.Steal;
import dev.lapidary.duel.DuelMove.TakeTokens;
import dev.lapidary.duel.DuelMove.Target;
import dev.lapidary.duel.DuelMove.UsePrivileges;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * Text form of a duel move without spaces, for the network protocol: a two-letter code and
 * colon separated fields, e.g. {@code TK:11,12,13} or {@code BY:41:0,2,1,0,0,0,1,0:_}.
 */
public final class DuelCodec {

    private DuelCodec() {
    }

    public static String encode(DuelMove move) {
        return switch (move) {
            case UsePrivileges(int count, List<Integer> cells) -> "UP:" + count + ":" + ints(cells);
            case Replenish() -> "RP";
            case TakeTokens(List<Integer> cells) -> "TK:" + ints(cells);
            case Reserve(int gold, List<Target> targets) -> {
                StringJoiner j = new StringJoiner(",");
                targets.forEach(t -> j.add(target(t)));
                yield "RS:" + gold + ":" + j;
            }
            case Buy(int id, Tokens payment, Token joker) -> "BY:" + id + ":" + payment.encode() + ":" + token(joker);
            case BuyCounterfeiter(int id, Tokens payment) -> "BC:" + id + ":" + payment.encode();
            case Pass() -> "PS";
            case PickCells(List<Integer> cells) -> "PK:" + ints(cells);
            case Steal(Token token) -> "ST:" + token.code();
            case ChooseRoyal(int id) -> "CR:" + id;
            case ChooseTarget(Target t) -> "CT:" + target(t);
            case ActivateExtraTurn(int id) -> "AE:" + id;
            case ActivateSteal(int id, Token token) -> "AS:" + id + ":" + token.code();
            case ActivateBribe(int id, int royal) -> "AB:" + id + ":" + royal;
            case ActivateDig(int id, int level, int keep, boolean swap) -> "AD:" + id + ":" + level + ":" + keep + ":" + (swap ? 1 : 0);
            case EndTurn() -> "ET";
            case Discard(Tokens tokens) -> "DC:" + tokens.encode();
        };
    }

    /** @throws IllegalArgumentException if the text is not a move */
    public static DuelMove decode(String text) {
        String[] f = text.split(":", -1);
        try {
            return switch (f[0]) {
                case "UP" -> new UsePrivileges(Integer.parseInt(f[1]), parseInts(f[2]));
                case "RP" -> new Replenish();
                case "TK" -> new TakeTokens(parseInts(f[1]));
                case "RS" -> {
                    List<Target> targets = new ArrayList<>();
                    for (String t : f[2].split(",", -1)) {
                        targets.add(parseTarget(t));
                    }
                    yield new Reserve(Integer.parseInt(f[1]), targets);
                }
                case "BY" -> new Buy(Integer.parseInt(f[1]), Tokens.decode(f[2]), parseToken(f[3]));
                case "BC" -> new BuyCounterfeiter(Integer.parseInt(f[1]), Tokens.decode(f[2]));
                case "PS" -> new Pass();
                case "PK" -> new PickCells(parseInts(f[1]));
                case "ST" -> new Steal(parseToken(f[1]));
                case "CR" -> new ChooseRoyal(Integer.parseInt(f[1]));
                case "CT" -> new ChooseTarget(parseTarget(f[1]));
                case "AE" -> new ActivateExtraTurn(Integer.parseInt(f[1]));
                case "AS" -> new ActivateSteal(Integer.parseInt(f[1]), parseToken(f[2]));
                case "AB" -> new ActivateBribe(Integer.parseInt(f[1]), Integer.parseInt(f[2]));
                case "AD" -> new ActivateDig(Integer.parseInt(f[1]), Integer.parseInt(f[2]),
                        Integer.parseInt(f[3]), f[4].equals("1"));
                case "ET" -> new EndTurn();
                case "DC" -> new Discard(Tokens.decode(f[1]));
                default -> throw new IllegalArgumentException("Unknown duel move: " + text);
            };
        } catch (IndexOutOfBoundsException | NullPointerException e) {
            throw new IllegalArgumentException("Malformed duel move: " + text, e);
        }
    }

    private static String target(Target t) {
        return switch (t) {
            case Target.PyramidCard(int id) -> "c" + id;
            case Target.Deck(int level) -> "d" + level;
            case Target.Market(int id) -> "m" + id;
            case Target.MarketDeck() -> "M";
        };
    }

    private static Target parseTarget(String s) {
        if (s.equals("M")) {
            return new Target.MarketDeck();
        }
        int n = Integer.parseInt(s.substring(1));
        return switch (s.charAt(0)) {
            case 'c' -> new Target.PyramidCard(n);
            case 'd' -> new Target.Deck(n);
            case 'm' -> new Target.Market(n);
            default -> throw new IllegalArgumentException("Unknown target: " + s);
        };
    }

    private static String token(Token t) {
        return t == null ? "_" : String.valueOf(t.code());
    }

    private static Token parseToken(String s) {
        if (s.equals("_")) {
            return null;
        }
        if (s.length() != 1) {
            throw new IllegalArgumentException("Malformed token: " + s);
        }
        return Token.fromCode(s.charAt(0));
    }

    private static String ints(List<Integer> values) {
        StringJoiner j = new StringJoiner(",");
        values.forEach(v -> j.add(Integer.toString(v)));
        return j.toString();
    }

    private static List<Integer> parseInts(String s) {
        List<Integer> out = new ArrayList<>();
        if (!s.isEmpty()) {
            for (String p : s.split(",", -1)) {
                out.add(Integer.parseInt(p));
            }
        }
        return out;
    }
}
