package dev.lapidary.assistant;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * What a role was asked and answered lately in this game, so it can build on it and not repeat
 * itself. Each request carries it as text: requests stay independent and cheap to cache.
 */
final class Conversation {

    private static final int REMEMBERED = 3;
    private static final int LONGEST = 700;

    private record Exchange(String asked, String answered) {
    }

    private final Deque<Exchange> exchanges = new ArrayDeque<>();

    synchronized void remember(String asked, String answered) {
        if (answered.isBlank()) {
            return;
        }
        exchanges.addLast(new Exchange(asked, answered.length() > LONGEST
                ? answered.substring(0, LONGEST) + "…" : answered));
        while (exchanges.size() > REMEMBERED) {
            exchanges.removeFirst();
        }
    }

    /** The exchanges as a section of a request, or empty if there were none. */
    synchronized String asSection() {
        if (exchanges.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder("<earlier_in_this_game>\n");
        for (Exchange e : exchanges) {
            out.append("Asked: ").append(e.asked()).append('\n').append("You answered: ").append(e.answered())
                    .append("\n\n");
        }
        return out.append("</earlier_in_this_game>\n").toString();
    }
}
