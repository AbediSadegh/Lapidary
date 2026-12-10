package dev.lapidary.net;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.Turn;
import dev.lapidary.core.TurnCodec;
import dev.lapidary.session.GameMode;


import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The LAN protocol: one UTF-8 text message per line, fields separated by single spaces. Free text
 * (names, chat) is URL-encoded so it never contains spaces or line breaks.
 *
 * <p>Games stay in sync by lockstep: the host sends the game mode, the seed and seat names once,
 * then every accepted move. Each peer replays the moves with the same rules engine.
 *
 * <pre>
 * client -> host   HELLO &lt;version&gt; &lt;name&gt;
 *                  REJOIN &lt;version&gt; &lt;token&gt;     instead of HELLO: takes back a seat in a running online game
 *                  TURN &lt;move&gt;
 *                  CHAT &lt;text&gt;
 * host -> client   WELCOME &lt;seat&gt; [&lt;token&gt;]     an online server adds the token REJOIN needs
 *                  REJECT &lt;reason&gt;
 *                  LOBBY &lt;mode&gt; &lt;name:kind&gt;...  kind is HOST, REMOTE, AI or OPEN
 *                  START &lt;seed&gt; &lt;yourSeat&gt; &lt;mode&gt; &lt;name:kind&gt;...  kind is HUMAN or AI-&lt;difficulty&gt;
 *                  RESUME &lt;moves&gt; &lt;seed&gt; &lt;yourSeat&gt; &lt;mode&gt; &lt;name:kind&gt;...
 *                                                 answers REJOIN like START; the next &lt;moves&gt; TURN
 *                                                 lines are the game so far
 *                  TURN &lt;seat&gt; &lt;move&gt;
 *                  DENIED &lt;reason&gt;              your TURN was illegal
 *                  CHAT &lt;from&gt; &lt;text&gt;           from is empty for system notices
 *                  REPLACED &lt;seat&gt;               a computer player took over the seat
 *                  RETURNED &lt;seat&gt;               the seat's player is back; the computer stops
 *                  COMMENT &lt;text&gt;                a line of live commentary from an online server
 *                  END &lt;reason&gt;                  the host closed the game
 * </pre>
 *
 * The mode is written as {@link GameMode#encode()}, a difficulty as its enum name, such as
 * {@code AI-HARD}. Moves are written by the game's ruleset:
 * {@link TurnCodec} for the classic game, {@link dev.lapidary.duel.DuelCodec} for the duel.
 */
public final class Protocol {

    /**
     * Version 4 added rejoining online games and live commentary; 3 added computer players'
     * difficulty to START; 2 added the game mode.
     */
    public static final String VERSION = "LAPIDARY-4";
    public static final int DEFAULT_PORT = 47810;
    public static final int DISCOVERY_PORT = 47811;
    /** Longest line either side accepts; protects against a misbehaving peer. */
    public static final int MAX_LINE = 4096;

    public static final String HELLO = "HELLO";
    public static final String REJOIN = "REJOIN";
    public static final String WELCOME = "WELCOME";
    public static final String REJECT = "REJECT";
    public static final String LOBBY = "LOBBY";
    public static final String START = "START";
    public static final String RESUME = "RESUME";
    public static final String TURN = "TURN";
    public static final String DENIED = "DENIED";
    public static final String CHAT = "CHAT";
    public static final String REPLACED = "REPLACED";
    public static final String RETURNED = "RETURNED";
    public static final String COMMENT = "COMMENT";
    public static final String END = "END";

    private Protocol() {
    }

    /** A classic turn in protocol form. */
    public static String encodeTurn(Turn turn) {
        return TurnCodec.encode(turn);
    }

    /** @throws ProtocolException if the text is not a well-formed classic turn */
    public static Turn decodeTurn(String text) {
        try {
            return TurnCodec.decode(text);
        } catch (IllegalArgumentException e) {
            throw new ProtocolException("Malformed turn: " + text);
        }
    }

    /** @throws ProtocolException if the text is not a game mode */
    public static GameMode decodeMode(String text) {
        try {
            return GameMode.decode(text);
        } catch (IllegalArgumentException e) {
            throw new ProtocolException("Unknown game mode: " + text);
        }
    }

    /** Marks empty text; URL encoding always escapes this character, so it cannot clash. */
    private static final String EMPTY_TEXT = "~";

    public static String encodeText(String text) {
        String encoded = URLEncoder.encode(text, StandardCharsets.UTF_8);
        return encoded.isEmpty() ? EMPTY_TEXT : encoded;
    }

    /** @throws ProtocolException if the text is not valid URL encoding */
    public static String decodeText(String text) {
        if (text.equals(EMPTY_TEXT)) {
            return "";
        }
        try {
            return URLDecoder.decode(text, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new ProtocolException("Malformed text: " + text);
        }
    }

    /** A seat in START: {@code HUMAN}, or {@code AI-HARD} and so on for a computer player. */
    public static String seatKind(Difficulty computer) {
        return computer == null ? "HUMAN" : "AI-" + computer.name();
    }

    /**
     * Reads a START seat kind.
     *
     * @return the computer player's difficulty, or null for a person
     * @throws ProtocolException if it is neither
     */
    public static Difficulty parseSeatKind(String kind) {
        if (kind.equals("HUMAN")) {
            return null;
        }
        if (kind.startsWith("AI-")) {
            try {
                return Difficulty.valueOf(kind.substring("AI-".length()));
            } catch (IllegalArgumentException e) {
                throw new ProtocolException("Unknown difficulty: " + kind);
            }
        }
        throw new ProtocolException("Unknown seat kind: " + kind);
    }

    /** Builds a message line from a command and fields. */
    public static String line(String command, Object... fields) {
        StringBuilder sb = new StringBuilder(command);
        for (Object field : fields) {
            sb.append(' ').append(field);
        }
        return sb.toString();
    }

    /** A parsed message: the command word and its fields. */
    public record Message(String command, List<String> fields) {

        public static Message parse(String line) {
            String[] parts = line.strip().split(" ");
            if (parts.length == 0 || parts[0].isEmpty()) {
                throw new ProtocolException("Empty message");
            }
            List<String> fields = new ArrayList<>(List.of(parts).subList(1, parts.length));
            return new Message(parts[0], List.copyOf(fields));
        }

        public String field(int index) {
            if (index >= fields.size()) {
                throw new ProtocolException(command + " is missing field " + (index + 1));
            }
            return fields.get(index);
        }

        public int intField(int index) {
            try {
                return Integer.parseInt(field(index));
            } catch (NumberFormatException e) {
                throw new ProtocolException(command + " field " + (index + 1) + " is not a number");
            }
        }

        public long longField(int index) {
            try {
                return Long.parseLong(field(index));
            } catch (NumberFormatException e) {
                throw new ProtocolException(command + " field " + (index + 1) + " is not a number");
            }
        }
    }
}
