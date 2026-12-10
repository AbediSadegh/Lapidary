package dev.lapidary.session;

import dev.lapidary.core.Expansion;
import dev.lapidary.core.Rules;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleBookTest {

    @Test
    void aGameGetsItsOwnPagesAndNoOthers() {
        String classic = RuleBook.forMode(GameMode.CLASSIC);
        assertTrue(classic.startsWith("# The classic game"));
        assertTrue(classic.contains(Rules.WINNING_POINTS + " points"), "the numbers come from the rules engine");
        assertFalse(classic.contains("# Module"));
        assertFalse(classic.contains("%d"), "every number is filled in");

        String cities = RuleBook.forMode(GameMode.classic(Set.of(Expansion.CITIES)));
        assertTrue(cities.contains("# Module: " + Expansion.CITIES.displayName()));
        assertFalse(cities.contains("# Module: " + Expansion.ORIENT.displayName()));

        String everything = RuleBook.forMode(GameMode.classic(EnumSet.allOf(Expansion.class)));
        for (Expansion module : Expansion.values()) {
            assertTrue(everything.contains(RuleBook.module(module)));
        }
    }

    @Test
    void theDuelHasItsOwnPagesWithTheCounterfeitersAsAModule() {
        String duel = RuleBook.forMode(GameMode.duel(false));
        assertTrue(duel.startsWith("# The duel"));
        assertFalse(duel.contains("Counterfeiters"));
        String counterfeiters = RuleBook.forMode(GameMode.duel(true));
        assertTrue(counterfeiters.contains("# Module: The Counterfeiters"));
        assertTrue(counterfeiters.contains(RuleBook.counterfeiters()));
        assertFalse(counterfeiters.contains(RuleBook.classic()));
    }
}
