package dev.lapidary.assistant;

import java.util.List;

/** Puts together the part of a request that changes: the position, what led to it, and the task. */
final class Requests {

    /** How many of the latest log lines a request includes. */
    static final int RECENT = 12;

    private Requests() {
    }

    static String compose(Table table, List<String> engineOptions, String earlier, String task) {
        StringBuilder out = new StringBuilder();
        out.append("<position>\n").append(Briefing.of(table)).append("</position>\n\n");
        List<String> recent = table.recent();
        out.append("<recent_turns>\n");
        if (recent.isEmpty()) {
            out.append("Nothing has been played yet.\n");
        } else {
            recent.subList(Math.max(0, recent.size() - RECENT), recent.size())
                    .forEach(line -> out.append("- ").append(line).append('\n'));
        }
        out.append("</recent_turns>\n\n");
        if (!engineOptions.isEmpty()) {
            out.append("<engine_options>\n");
            engineOptions.forEach(option -> out.append(option).append('\n'));
            out.append("</engine_options>\n\n");
        }
        if (!earlier.isEmpty()) {
            out.append(earlier).append('\n');
        }
        out.append("<task>\n").append(task).append("\n</task>");
        return out.toString();
    }
}
