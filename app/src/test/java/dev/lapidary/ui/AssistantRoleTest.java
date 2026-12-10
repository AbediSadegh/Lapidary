package dev.lapidary.ui;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.session.Seat;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Which part Claude plays beside each kind of game. */
class AssistantRoleTest {

    @Test
    void onePersonAgainstTheComputerGetsACoach() {
        assertEquals(Optional.of(AssistantPanel.Role.COACH), AssistantPanel.roleFor(true, List.of(Seat.human("Ada"),
                Seat.ai("Agate", Difficulty.HARD), Seat.ai("Beryl", Difficulty.EASY))));
    }

    @Test
    void friendsSharingTheScreenGetAnAnalyst() {
        assertEquals(Optional.of(AssistantPanel.Role.ANALYST), AssistantPanel.roleFor(true, List.of(Seat.human("Ada"),
                Seat.human("Bo"), Seat.ai("Agate", Difficulty.NORMAL))));
    }

    @Test
    void gamesOverTheNetworkOrWithNoOneHereGetNeither() {
        assertEquals(Optional.empty(), AssistantPanel.roleFor(true, List.of(Seat.human("Ada"), Seat.remote("Bo"))),
                "online and LAN games; online ones may have the server's commentator instead");
        assertEquals(Optional.empty(), AssistantPanel.roleFor(true, List.of(Seat.ai("Agate", Difficulty.EASY),
                Seat.ai("Beryl", Difficulty.HARD))));
    }

    @Test
    void aGameJoinedOverTheNetworkGetsNeitherEvenAgainstComputersAlone() {
        assertEquals(Optional.empty(), AssistantPanel.roleFor(false, List.of(Seat.human("Ada"),
                Seat.ai("Beryl", Difficulty.NORMAL))), "an online game against the server's computer");
    }
}
