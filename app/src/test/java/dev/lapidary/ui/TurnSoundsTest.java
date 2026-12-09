package dev.lapidary.ui;

import dev.lapidary.ai.AiPlayer;
import dev.lapidary.ai.Difficulty;
import dev.lapidary.audio.SoundEffect;
import dev.lapidary.core.Action.BuyCard;
import dev.lapidary.core.Action.Pass;
import dev.lapidary.core.Action.ReserveCard;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.Action.TakeGems;
import dev.lapidary.core.Card;
import dev.lapidary.core.Expansion;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Gem;
import dev.lapidary.core.Rules;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.Turn;
import dev.lapidary.duel.DuelAi;
import dev.lapidary.duel.DuelMove;
import dev.lapidary.duel.DuelRules;
import dev.lapidary.duel.DuelState;
import dev.lapidary.session.Seat;
import dev.lapidary.ui.TurnSounds.Cue;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TurnSoundsTest {

    private static List<SoundEffect> classic(GameState before, Turn turn) {
        GameState after = Rules.apply(before, turn);
        return TurnSounds.classic(before, after, TurnEffects.of(before, turn, after)).stream().map(Cue::effect).toList();
    }

    @Test
    void takingGemsClinksTokens() {
        GameState game = GameState.newGame(List.of("Ada", "Bo"), 3L);
        assertEquals(List.of(SoundEffect.TOKENS),
                classic(game, Turn.of(new TakeGems(TokenSet.ofEach(List.of(Gem.WHITE, Gem.RED, Gem.BLUE))))));
    }

    @Test
    void reservingSoundsTheCardTheGoldAndTheNewCard() {
        GameState game = GameState.newGame(List.of("Ada", "Bo"), 3L);
        Card card = game.display(1).getFirst();
        assertEquals(List.of(SoundEffect.RESERVE, SoundEffect.GOLD, SoundEffect.CARD_DEAL),
                classic(game, Turn.of(new ReserveCard(card.id()))));
        assertEquals(List.of(SoundEffect.RESERVE, SoundEffect.GOLD),
                classic(game, Turn.of(new ReserveFromDeck(2))), "a blind reserve deals no new card");
    }

    @Test
    void passingIsSilent() {
        GameState game = GameState.newGame(List.of("Ada", "Bo"), 3L);
        assertTrue(TurnSounds.classic(game, game, List.of()).isEmpty());
        assertTrue(TurnEffects.of(game, Turn.of(new Pass()), game).isEmpty());
    }

    @Test
    void wholeClassicGamesSoundEveryPurchasePatronAndFinalRound() {
        GameState state = GameState.newGame(List.of("Ada", "Bo", "Cy"), 11L, EnumSet.allOf(Expansion.class));
        AiPlayer[] players = {new AiPlayer(Difficulty.HARD, 1), new AiPlayer(Difficulty.NORMAL, 2),
                new AiPlayer(Difficulty.HARD, 3)};
        Set<SoundEffect> heard = new HashSet<>();
        for (int turns = 0; !state.isGameOver() && turns < 400; turns++) {
            Turn turn = players[state.currentPlayer()].chooseTurn(state);
            List<SoundEffect> sounds = classic(state, turn);
            assertEquals(new HashSet<>(sounds).size(), sounds.size(), "each sound at most once per turn");
            if (turn.action() instanceof BuyCard) {
                assertTrue(sounds.contains(SoundEffect.BUY), "buying is heard");
            }
            if (turn.action() instanceof TakeGems) {
                assertTrue(sounds.contains(SoundEffect.TOKENS), "taking gems is heard");
            }
            heard.addAll(sounds);
            state = Rules.apply(state, turn);
        }
        assertTrue(state.isGameOver());
        assertTrue(heard.containsAll(List.of(SoundEffect.BUY, SoundEffect.TOKENS, SoundEffect.FINAL_ROUND,
                SoundEffect.STRONGHOLD)), "heard " + heard);
    }

    @Test
    void wholeDuelsSoundTokensPurchasesAndPrivileges() {
        DuelState state = DuelState.newGame(List.of("Ada", "Bo"), 5L, true);
        DuelAi[] players = {new DuelAi(Difficulty.HARD, 1), new DuelAi(Difficulty.NORMAL, 2)};
        Set<SoundEffect> heard = new HashSet<>();
        for (int moves = 0; !state.isGameOver() && moves < 3000; moves++) {
            DuelMove move = players[state.currentPlayer()].choose(state);
            DuelState after = DuelRules.apply(state, move);
            List<Cue> cues = TurnSounds.duel(state, after);
            cues.forEach(c -> assertTrue(c.delay() >= 0 && c.delay() < 1));
            if (after.player(state.currentPlayer()).cards().size() > state.current().cards().size()) {
                assertTrue(cues.stream().anyMatch(c -> c.effect() == SoundEffect.BUY));
            }
            cues.forEach(c -> heard.add(c.effect()));
            state = after;
        }
        assertTrue(state.isGameOver());
        assertTrue(heard.containsAll(List.of(SoundEffect.BUY, SoundEffect.TOKENS, SoundEffect.PRIVILEGE)),
                "heard " + heard);
    }

    @Test
    void defeatIsOnlyForASingleLosingPerson() {
        List<Seat> solo = List.of(Seat.human("Ada"), Seat.ai("Bo", Difficulty.EASY));
        assertEquals(SoundEffect.VICTORY, TurnSounds.ending(solo, List.of(0)));
        assertEquals(SoundEffect.DEFEAT, TurnSounds.ending(solo, List.of(1)));
        List<Seat> friends = List.of(Seat.human("Ada"), Seat.human("Bo"));
        assertEquals(SoundEffect.VICTORY, TurnSounds.ending(friends, List.of(1)));
        List<Seat> computers = List.of(Seat.ai("A", Difficulty.EASY), Seat.ai("B", Difficulty.HARD));
        assertEquals(SoundEffect.VICTORY, TurnSounds.ending(computers, List.of(1)));
    }

    @Test
    void iconFilesHaveValidHeaders() {
        byte[] png16 = {1, 2, 3};
        byte[] png256 = {4, 5, 6, 7};
        byte[] ico = IconFiles.ico(List.of(new IconFiles.Png(16, png16), new IconFiles.Png(256, png256)));
        assertEquals(6 + 2 * 16 + 7, ico.length);
        assertEquals(1, ico[2], "type 1 is an icon");
        assertEquals(2, ico[4], "two images");
        assertEquals(16, ico[6], "first image width");
        assertEquals(0, ico[6 + 16], "256 is written as 0");
        assertEquals(6 + 32, littleInt(ico, 6 + 12), "first image follows the directory");
        assertEquals(6 + 32 + 3, littleInt(ico, 6 + 16 + 12));

        byte[] icns = IconFiles.icns(List.of(new IconFiles.Png(16, png16), new IconFiles.Png(1024, png256)));
        assertEquals("icns", new String(icns, 0, 4, StandardCharsets.US_ASCII));
        assertEquals(icns.length, bigInt(icns, 4), "the header holds the whole length");
        assertEquals("icp4", new String(icns, 8, 4, StandardCharsets.US_ASCII));
        assertEquals(8 + 3, bigInt(icns, 12));
        assertEquals("ic10", new String(icns, 8 + 11, 4, StandardCharsets.US_ASCII));
    }

    private static int littleInt(byte[] b, int at) {
        return (b[at] & 0xff) | (b[at + 1] & 0xff) << 8 | (b[at + 2] & 0xff) << 16 | (b[at + 3] & 0xff) << 24;
    }

    private static int bigInt(byte[] b, int at) {
        return (b[at] & 0xff) << 24 | (b[at + 1] & 0xff) << 16 | (b[at + 2] & 0xff) << 8 | (b[at + 3] & 0xff);
    }
}
