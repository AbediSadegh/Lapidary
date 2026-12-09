package dev.lapidary.session;

import dev.lapidary.core.Expansion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Which game is played: the classic game with any of its expansion modules, or the two-player
 * duel, optionally with the counterfeiters module.
 */
public record GameMode(Family family, Set<Expansion> expansions, boolean counterfeiters) {

    /** The two rule families. */
    public enum Family { CLASSIC, DUEL }

    public static final GameMode CLASSIC = new GameMode(Family.CLASSIC, Set.of(), false);
    public static final GameMode DUEL = new GameMode(Family.DUEL, Set.of(), false);

    public GameMode {
        Objects.requireNonNull(family);
        EnumSet<Expansion> copy = EnumSet.noneOf(Expansion.class);
        copy.addAll(expansions);
        if (family == Family.DUEL && !copy.isEmpty()) {
            throw new IllegalArgumentException("The duel has no classic expansions");
        }
        if (family == Family.CLASSIC && counterfeiters) {
            throw new IllegalArgumentException("Counterfeiters belong to the duel");
        }
        expansions = Collections.unmodifiableSet(copy);
    }

    public static GameMode classic(Set<Expansion> expansions) {
        return new GameMode(Family.CLASSIC, expansions, false);
    }

    public static GameMode duel(boolean counterfeiters) {
        return new GameMode(Family.DUEL, Set.of(), counterfeiters);
    }

    public int minPlayers() {
        return 2;
    }

    public int maxPlayers() {
        return family == Family.DUEL ? 2 : 4;
    }

    /** A short title such as "Lapidary Duel". */
    public String title() {
        return family == Family.DUEL ? "Lapidary Duel" : "Lapidary";
    }

    /** Title and modules, for lobbies and window titles. */
    public String describe() {
        List<String> parts = new ArrayList<>();
        expansions.forEach(e -> parts.add(e.displayName()));
        if (counterfeiters) {
            parts.add("Counterfeiters");
        }
        return parts.isEmpty() ? title() : title() + " · " + String.join(", ", parts);
    }

    /** Compact text form without spaces, e.g. {@code CLASSIC:CITIES,ORIENT} or {@code DUEL:COUNTERFEITERS}. */
    public String encode() {
        List<String> parts = new ArrayList<>();
        expansions.forEach(e -> parts.add(e.name()));
        if (counterfeiters) {
            parts.add("COUNTERFEITERS");
        }
        return parts.isEmpty() ? family.name() : family.name() + ":" + String.join(",", parts);
    }

    /** @throws IllegalArgumentException if the text is not a valid mode */
    public static GameMode decode(String text) {
        String[] head = text.split(":", 2);
        Family family = Family.valueOf(head[0]);
        EnumSet<Expansion> expansions = EnumSet.noneOf(Expansion.class);
        boolean counterfeiters = false;
        if (head.length == 2 && !head[1].isEmpty()) {
            for (String part : head[1].split(",")) {
                if (part.equals("COUNTERFEITERS")) {
                    counterfeiters = true;
                } else {
                    expansions.add(Expansion.valueOf(part));
                }
            }
        }
        return new GameMode(family, expansions, counterfeiters);
    }
}
