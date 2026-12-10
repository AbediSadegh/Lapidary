package dev.lapidary.assistant;

import dev.lapidary.duel.Ability;
import dev.lapidary.duel.Counterfeiter;
import dev.lapidary.duel.DuelCard;
import dev.lapidary.duel.DuelPlayer;
import dev.lapidary.duel.DuelRules;
import dev.lapidary.duel.DuelState;
import dev.lapidary.duel.Pending;
import dev.lapidary.duel.Royal;
import dev.lapidary.duel.Token;
import dev.lapidary.duel.Tokens;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** The duel written out; see {@link Briefing}. */
final class DuelBriefing {

    private static final int LEVELS = 3;

    private DuelBriefing() {
    }

    static String write(DuelState s, int viewer, List<String> seats) {
        StringBuilder out = new StringBuilder();
        out.append("The duel").append(s.counterfeiters() ? " with the Counterfeiters" : "").append(". Turn ")
                .append(s.turns() + 1).append(".\n");
        out.append("A player wins at once on reaching ").append(DuelRules.WIN_POINTS).append(" points, ")
                .append(DuelRules.WIN_CROWNS).append(" crowns, or ").append(DuelRules.WIN_COLOR_POINTS)
                .append(" points in cards of one colour.\n");
        if (s.isGameOver()) {
            out.append("The game is over. Won by ").append(s.player(s.winner()).name()).append(".\n");
        } else {
            out.append(s.current().name()).append(" is to play");
            out.append(switch (s.phase()) {
                case MAIN -> ".";
                case END -> ", has made the main action, and may use end-of-turn powers.";
                default -> " and must first return tokens down to the limit.";
            });
            s.nextPending().ifPresent(p -> out.append(" Waiting on a decision: ").append(pending(p)).append('.'));
            if (s.extraTurn()) {
                out.append(" Another turn follows this one.");
            }
            out.append('\n');
        }

        out.append("\nToken board (").append(DuelState.SIZE).append(" by ").append(DuelState.SIZE)
                .append("; a line of up to three adjacent tokens may be taken; '.' is empty):\n");
        for (int row = 0; row < DuelState.SIZE; row++) {
            List<String> cells = new ArrayList<>();
            for (int col = 0; col < DuelState.SIZE; col++) {
                Token token = s.cell(row * DuelState.SIZE + col);
                cells.add(token == null ? "." : String.valueOf(Character.toUpperCase(token.code())));
            }
            out.append("  ").append(String.join(" ", cells)).append('\n');
        }
        out.append("  Key: ").append(legend()).append('\n');
        out.append("Tokens in the bag: ").append(s.bag().total()).append(". Privileges on the table: ")
                .append(s.tablePrivileges()).append(".\n");

        out.append("\nCards for sale:\n");
        for (int level = LEVELS; level >= 1; level--) {
            out.append("Level ").append(level).append(" (").append(s.deck(level).size()).append(" left in the deck):\n");
            for (DuelCard card : s.pyramid(level)) {
                out.append("- ").append(card(card)).append('\n');
            }
        }
        out.append("\nRoyals that can be won:\n");
        for (Royal royal : s.royals()) {
            out.append("- ").append(royal.name()).append(": ").append(royal.points()).append(" points. ")
                    .append(royal.power().text()).append('\n');
        }
        if (s.counterfeiters()) {
            out.append("\nCounterfeiters for sale:\n");
            for (Counterfeiter c : s.market()) {
                out.append("- ").append(c.name());
                if (c.color() != null) {
                    out.append(" (").append(token(c.color())).append(')');
                }
                out.append(", costs ").append(tokens(c.cost())).append(". ").append(c.power().text()).append('\n');
            }
        }

        out.append("\nPlayers:\n");
        for (int i = 0; i < s.players().size(); i++) {
            DuelPlayer p = s.player(i);
            out.append(i + 1).append(". ").append(p.name());
            String who = i < seats.size() ? seats.get(i) : "";
            if (!who.isEmpty()) {
                out.append(" — ").append(who);
            }
            out.append(": ").append(p.points()).append(" points, ").append(p.crowns()).append(" crowns, best colour ")
                    .append(p.bestColorPoints()).append(" points\n");
            out.append("   tokens: ").append(tokens(p.tokens())).append(" (").append(p.tokens().total()).append(" of ")
                    .append(DuelRules.MAX_TOKENS).append(")\n");
            out.append("   bonuses from cards: ").append(tokens(p.bonuses())).append("; cards bought: ")
                    .append(p.cards().size()).append("; privileges: ").append(p.privileges()).append('\n');
            if (!p.royals().isEmpty()) {
                out.append("   royals: ").append(p.royals().stream().map(Royal::name).collect(Collectors.joining(", ")))
                        .append('\n');
            }
            if (!p.counterfeiters().isEmpty()) {
                out.append("   counterfeiters: ").append(p.counterfeiters().stream().map(Counterfeiter::name)
                        .collect(Collectors.joining(", "))).append('\n');
            }
            out.append("   reserved: ").append(reserved(p, i, viewer)).append('\n');
        }
        return out.toString();
    }

    private static String reserved(DuelPlayer p, int seat, int viewer) {
        if (p.reserved().isEmpty()) {
            return "nothing";
        }
        List<String> cards = new ArrayList<>();
        for (DuelPlayer.Reserved r : p.reserved()) {
            cards.add(r.blind() && seat != viewer ? "a face-down level " + r.card().level() + " card" : card(r.card()));
        }
        return String.join("; ", cards);
    }

    static String card(DuelCard card) {
        StringBuilder out = new StringBuilder(card.name()).append(" — ");
        out.append(card.points()).append(card.points() == 1 ? " point" : " points");
        if (card.crowns() > 0) {
            out.append(", ").append(card.crowns()).append(card.crowns() == 1 ? " crown" : " crowns");
        }
        if (card.color() != null && card.bonus() > 0) {
            out.append(", ").append(card.bonus()).append(' ').append(token(card.color()))
                    .append(card.bonus() == 1 ? " bonus" : " bonuses");
        }
        out.append(", costs ").append(card.cost().isEmpty() ? "nothing" : tokens(card.cost()));
        if (card.ability() != Ability.NONE) {
            out.append(". ").append(card.ability().text());
        }
        return out.toString();
    }

    static String tokens(Tokens tokens) {
        List<String> parts = new ArrayList<>();
        for (Token token : Token.values()) {
            if (tokens.get(token) > 0) {
                parts.add(tokens.get(token) + " " + token(token));
            }
        }
        return parts.isEmpty() ? "none" : String.join(", ", parts);
    }

    private static String legend() {
        List<String> keys = new ArrayList<>();
        for (Token token : Token.values()) {
            if (token != Token.GLASS) {
                keys.add(Character.toUpperCase(token.code()) + " " + token(token));
            }
        }
        return String.join(", ", keys);
    }

    static String token(Token token) {
        return token.displayName().toLowerCase(Locale.ROOT);
    }

    private static String pending(Pending p) {
        String what = p.kind().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return p.color() == null ? what : what + " (" + token(p.color()) + ")";
    }
}
