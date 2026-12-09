package dev.lapidary.core;

import dev.lapidary.core.Action.BuyCard;
import dev.lapidary.core.Action.FreeTake;
import dev.lapidary.core.Action.Pass;
import dev.lapidary.core.Action.Purchase;
import dev.lapidary.core.Action.ReserveCard;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.Action.TakeGems;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * Text form of a classic turn, without spaces, for the network protocol.
 *
 * <p>A turn is {@code action/discards/patron/post/conquest}. Actions are {@code T:<tokens>[:<gem>]},
 * {@code R:<cardId>}, {@code D:<tier>:<orient 0|1>:<keep>}, {@code B:<cardId>[;<decisions>]} or
 * {@code P}; tokens are six comma separated counts and gems their one-letter codes. Purchase
 * decisions are {@code key=value} pairs separated by {@code ;}: {@code a} association, {@code s}
 * sacrificed card ids, {@code g} Orient gold card ids, {@code f} free cards as
 * {@code id.gem} joined by {@code +}, {@code h} stronghold as {@code P<to>}, {@code M<from>-<to>}
 * or {@code R<card>}, and {@code p} the Counting House gem. Post and conquest are {@code -} when
 * absent. Example: {@code T:1,1,1,0,0,0/0,0,0,0,0,0/-1/-/-}.
 */
public final class TurnCodec {

    private static final String NONE = "-";

    private TurnCodec() {
    }

    public static String encode(Turn turn) {
        return encodeAction(turn.action()) + "/" + turn.discards().encode() + "/" + turn.patronId()
                + "/" + (turn.post() == null ? NONE : turn.post().name())
                + "/" + (turn.conquest() == null ? NONE : encodeAction(turn.conquest()));
    }

    /** @throws IllegalArgumentException if the text is not a well-formed turn */
    public static Turn decode(String text) {
        String[] parts = text.split("/", -1);
        if (parts.length != 3 && parts.length != 5) {
            throw new IllegalArgumentException("Malformed turn: " + text);
        }
        Action action = decodeAction(parts[0]);
        TokenSet discards = TokenSet.decode(parts[1]);
        int patron = Integer.parseInt(parts[2]);
        if (parts.length == 3) {
            return new Turn(action, discards, patron);
        }
        TradingPost post = parts[3].equals(NONE) ? null : TradingPost.valueOf(parts[3]);
        BuyCard conquest = null;
        if (!parts[4].equals(NONE)) {
            if (!(decodeAction(parts[4]) instanceof BuyCard buy)) {
                throw new IllegalArgumentException("A conquest must be a purchase: " + text);
            }
            conquest = buy;
        }
        return new Turn(action, conquest, discards, patron, post);
    }

    public static String encodeAction(Action action) {
        return switch (action) {
            case TakeGems(TokenSet gems, Gem extra) -> "T:" + gems.encode() + (extra == null ? "" : ":" + extra.code());
            case ReserveCard(int id) -> "R:" + id;
            case ReserveFromDeck(int tier, boolean orient, int keep) -> "D:" + tier + ":" + (orient ? 1 : 0) + ":" + keep;
            case BuyCard(int id, Purchase p) -> "B:" + id + encodePurchase(p);
            case Pass() -> "P";
        };
    }

    public static Action decodeAction(String text) {
        if (text.equals("P")) {
            return new Pass();
        }
        if (text.length() < 3 || text.charAt(1) != ':') {
            throw new IllegalArgumentException("Malformed action: " + text);
        }
        String arg = text.substring(2);
        return switch (text.charAt(0)) {
            case 'T' -> {
                String[] p = arg.split(":", -1);
                yield new TakeGems(TokenSet.decode(p[0]), p.length > 1 ? gem(p[1]) : null);
            }
            case 'R' -> new ReserveCard(Integer.parseInt(arg));
            case 'D' -> {
                String[] p = arg.split(":", -1);
                yield p.length == 1
                        ? new ReserveFromDeck(Integer.parseInt(p[0]))
                        : new ReserveFromDeck(Integer.parseInt(p[0]), p[1].equals("1"), Integer.parseInt(p[2]));
            }
            case 'B' -> decodeBuy(arg);
            default -> throw new IllegalArgumentException("Unknown action: " + text);
        };
    }

    private static String encodePurchase(Purchase p) {
        StringBuilder sb = new StringBuilder();
        if (p.association() != null) {
            sb.append(";a=").append(p.association().code());
        }
        if (!p.sacrifice().isEmpty()) {
            sb.append(";s=").append(ids(p.sacrifice()));
        }
        if (!p.goldCards().isEmpty()) {
            sb.append(";g=").append(ids(p.goldCards()));
        }
        if (p.free() != null) {
            StringJoiner chain = new StringJoiner("+");
            for (FreeTake t = p.free(); t != null; t = t.next()) {
                chain.add(t.cardId() + "." + (t.association() == null ? "_" : String.valueOf(t.association().code())));
            }
            sb.append(";f=").append(chain);
        }
        if (p.stronghold() != null) {
            sb.append(";h=").append(switch (p.stronghold()) {
                case StrongholdMove.Place(int to) -> "P" + to;
                case StrongholdMove.Move(int from, int to) -> "M" + from + "-" + to;
                case StrongholdMove.Remove(int id) -> "R" + id;
            });
        }
        if (p.postGem() != null) {
            sb.append(";p=").append(p.postGem().code());
        }
        return sb.toString();
    }

    private static BuyCard decodeBuy(String arg) {
        String[] fields = arg.split(";", -1);
        Purchase p = Purchase.NONE;
        for (int i = 1; i < fields.length; i++) {
            String[] kv = fields[i].split("=", 2);
            if (kv.length != 2) {
                throw new IllegalArgumentException("Malformed purchase: " + arg);
            }
            String v = kv[1];
            p = switch (kv[0]) {
                case "a" -> p.withAssociation(gem(v));
                case "s" -> p.withSacrifice(parseIds(v));
                case "g" -> p.withGoldCards(parseIds(v));
                case "f" -> p.withFree(parseChain(v.split("\\+"), 0));
                case "h" -> p.withStronghold(parseStronghold(v));
                case "p" -> p.withPostGem(gem(v));
                default -> throw new IllegalArgumentException("Unknown purchase field: " + kv[0]);
            };
        }
        return new BuyCard(Integer.parseInt(fields[0]), p);
    }

    private static FreeTake parseChain(String[] links, int index) {
        if (index >= links.length) {
            return null;
        }
        String[] parts = links[index].split("\\.", -1);
        if (parts.length != 2) {
            throw new IllegalArgumentException("Malformed free card: " + links[index]);
        }
        return new FreeTake(Integer.parseInt(parts[0]), parts[1].equals("_") ? null : gem(parts[1]),
                parseChain(links, index + 1));
    }

    private static StrongholdMove parseStronghold(String v) {
        if (v.length() < 2) {
            throw new IllegalArgumentException("Malformed stronghold move: " + v);
        }
        String rest = v.substring(1);
        return switch (v.charAt(0)) {
            case 'P' -> new StrongholdMove.Place(Integer.parseInt(rest));
            case 'R' -> new StrongholdMove.Remove(Integer.parseInt(rest));
            case 'M' -> {
                String[] p = rest.split("-", -1);
                if (p.length != 2) {
                    throw new IllegalArgumentException("Malformed stronghold move: " + v);
                }
                yield new StrongholdMove.Move(Integer.parseInt(p[0]), Integer.parseInt(p[1]));
            }
            default -> throw new IllegalArgumentException("Malformed stronghold move: " + v);
        };
    }

    private static Gem gem(String code) {
        if (code.length() != 1) {
            throw new IllegalArgumentException("Malformed gem: " + code);
        }
        return Gem.fromCode(code.charAt(0));
    }

    private static String ids(List<Integer> ids) {
        StringJoiner j = new StringJoiner(",");
        ids.forEach(id -> j.add(Integer.toString(id)));
        return j.toString();
    }

    private static List<Integer> parseIds(String text) {
        List<Integer> ids = new ArrayList<>();
        for (String s : text.split(",", -1)) {
            ids.add(Integer.parseInt(s));
        }
        return ids;
    }
}
