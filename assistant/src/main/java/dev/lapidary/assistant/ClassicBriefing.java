package dev.lapidary.assistant;

import dev.lapidary.core.Card;
import dev.lapidary.core.CardKind;
import dev.lapidary.core.City;
import dev.lapidary.core.Expansion;
import dev.lapidary.core.Garrison;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Gem;
import dev.lapidary.core.Patron;
import dev.lapidary.core.PlayerState;
import dev.lapidary.core.Reservation;
import dev.lapidary.core.Rules;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.TradingPost;
import dev.lapidary.core.TurnDescriber;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** The classic game written out; see {@link Briefing}. */
final class ClassicBriefing {

    private ClassicBriefing() {
    }

    static String write(GameState s, int viewer, List<String> seats) {
        StringBuilder out = new StringBuilder();
        out.append("The classic game, ").append(s.playerCount()).append(" players");
        if (!s.expansions().isEmpty()) {
            out.append(", with ").append(s.expansions().stream().map(Expansion::displayName)
                    .collect(Collectors.joining(", ")));
        }
        out.append(". Round ").append(s.round()).append(".\n");
        if (s.isGameOver()) {
            out.append("The game is over. Won by ").append(s.winners().stream().map(i -> s.player(i).name())
                    .collect(Collectors.joining(" and "))).append(".\n");
        } else {
            out.append(s.current().name()).append(" is to play.");
            if (s.isFinalRound()) {
                out.append(" This is the final round: the game ends when it is complete.");
            }
            out.append('\n');
        }
        out.append("Bank: ").append(everyColor(s.bank())).append(".\n");

        if (s.uses(Expansion.CITIES)) {
            out.append("\nCities (the first player to fulfil one at the end of their turn ends the game):\n");
            for (City city : s.cities()) {
                out.append("- ").append(city.name()).append(": ").append(city.points()).append(" points, needs ")
                        .append(requirement(city.requirement()));
                if (city.sameColor() > 0) {
                    out.append(", and ").append(city.sameColor()).append(" bonuses of any one colour");
                }
                out.append('\n');
            }
        } else {
            out.append("\nPatrons (each visits the first player whose bonuses meet its requirement):\n");
            for (Patron patron : s.patrons()) {
                out.append("- ").append(patron.name()).append(": ").append(patron.points()).append(" points, needs ")
                        .append(requirement(patron.requirement())).append(" in bonuses\n");
            }
        }
        if (s.uses(Expansion.TRADING_POSTS)) {
            out.append("\nTrading posts (gained by meeting the bonuses shown):\n");
            for (TradingPost post : TradingPost.values()) {
                out.append("- ").append(post.displayName()).append(": needs ").append(requirement(post.requirement()))
                        .append(". ").append(post.power()).append('\n');
            }
        }

        out.append("\nCards for sale:\n");
        for (int tier = GameState.TIERS; tier >= 1; tier--) {
            out.append("Tier ").append(TurnDescriber.roman(tier)).append(" (").append(s.deck(tier).size())
                    .append(" left in the deck):\n");
            for (Card card : s.display(tier)) {
                out.append("- ").append(card(card, s)).append('\n');
            }
            if (s.uses(Expansion.ORIENT) && !s.orientDisplay(tier).isEmpty()) {
                out.append("Orient tier ").append(TurnDescriber.roman(tier)).append(" (").append(s.orientDeck(tier).size())
                        .append(" left):\n");
                for (Card card : s.orientDisplay(tier)) {
                    out.append("- ").append(card(card, s)).append('\n');
                }
            }
        }

        out.append("\nPlayers, in turn order:\n");
        for (int i = 0; i < s.playerCount(); i++) {
            PlayerState p = s.player(i);
            out.append(i + 1).append(". ").append(p.name());
            String who = i < seats.size() ? seats.get(i) : "";
            if (!who.isEmpty()) {
                out.append(" — ").append(who);
            }
            out.append(": ").append(p.points()).append(p.points() == 1 ? " point" : " points").append('\n');
            out.append("   tokens: ").append(tokens(p.tokens())).append(" (").append(p.tokens().total()).append(" of ")
                    .append(Rules.MAX_TOKENS).append(")\n");
            out.append("   bonuses from cards: ").append(tokens(p.bonuses())).append("; cards bought: ")
                    .append(p.purchased().size()).append('\n');
            if (!p.patrons().isEmpty()) {
                out.append("   patrons: ").append(p.patrons().stream().map(Patron::name)
                        .collect(Collectors.joining(", "))).append('\n');
            }
            if (s.uses(Expansion.CITIES) && s.fulfilsCity(i)) {
                out.append("   fulfils a city's requirement\n");
            }
            if (!p.posts().isEmpty()) {
                out.append("   trading posts: ").append(p.posts().stream().map(TradingPost::displayName)
                        .collect(Collectors.joining(", "))).append('\n');
            }
            if (s.uses(Expansion.STRONGHOLDS)) {
                out.append("   strongholds not yet placed: ").append(s.strongholdsInSupply(i)).append('\n');
            }
            out.append("   reserved: ").append(reserved(p, i, viewer, s)).append('\n');
        }
        return out.toString();
    }

    /** A player's hand: their own cards and face-up reserves by name, others' face-down cards by tier only. */
    private static String reserved(PlayerState p, int seat, int viewer, GameState s) {
        if (p.reserved().isEmpty()) {
            return "nothing";
        }
        List<String> cards = new ArrayList<>();
        for (Reservation r : p.reserved()) {
            if (r.blind() && seat != viewer) {
                cards.add("a face-down tier " + TurnDescriber.roman(r.card().tier()) + " card");
            } else {
                cards.add(card(r.card(), s));
            }
        }
        return String.join("; ", cards);
    }

    static String card(Card card, GameState s) {
        StringBuilder out = new StringBuilder(card.name()).append(" — ");
        out.append(card.points()).append(card.points() == 1 ? " point, " : " points, ");
        out.append(card.bonus() == null ? "no bonus" : gem(card.bonus()) + " bonus");
        out.append(", costs ").append(card.cost().isEmpty() ? "nothing" : tokens(card.cost()));
        if (card.kind() != CardKind.STANDARD) {
            out.append(". ").append(card.kind().description());
        }
        s.garrison(card.id()).map(Garrison::count).ifPresent(count -> out.append(". ")
                .append(s.player(s.garrison(card.id()).orElseThrow().seat()).name()).append(" has ").append(count)
                .append(count == 1 ? " stronghold" : " strongholds").append(" on it"));
        return out.toString();
    }

    static String tokens(TokenSet tokens) {
        List<String> parts = new ArrayList<>();
        for (Gem gem : Gem.values()) {
            if (tokens.get(gem) > 0) {
                parts.add(tokens.get(gem) + " " + gem(gem));
            }
        }
        return parts.isEmpty() ? "none" : String.join(", ", parts);
    }

    /** Every pile, empty ones too: an empty pile matters to what can be taken. */
    private static String everyColor(TokenSet tokens) {
        List<String> parts = new ArrayList<>();
        for (Gem gem : Gem.values()) {
            parts.add(tokens.get(gem) + " " + gem(gem));
        }
        return String.join(", ", parts);
    }

    private static String requirement(TokenSet requirement) {
        return tokens(requirement);
    }

    static String gem(Gem gem) {
        return gem.displayName().toLowerCase(Locale.ROOT);
    }
}
