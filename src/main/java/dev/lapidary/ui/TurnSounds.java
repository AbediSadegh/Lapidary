package dev.lapidary.ui;

import dev.lapidary.audio.SoundEffect;
import dev.lapidary.core.Gem;
import dev.lapidary.core.GameState;
import dev.lapidary.core.PlayerState;
import dev.lapidary.duel.DuelPlayer;
import dev.lapidary.duel.DuelState;
import dev.lapidary.session.Seat;
import dev.lapidary.session.SeatKind;
import dev.lapidary.ui.TurnEffects.Piece;
import dev.lapidary.ui.TurnEffects.Place;
import dev.lapidary.ui.TurnEffects.Transfer;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Chooses the sounds for a move from what changed on the table, timed to match the animations.
 * Pure logic, so it can be tested without sound.
 */
final class TurnSounds {

    /** A sound and how many seconds after the move it should start. */
    record Cue(SoundEffect effect, double delay) {
    }

    private TurnSounds() {
    }

    /** The sounds of a classic turn, given the pieces that moved. */
    static List<Cue> classic(GameState before, GameState after, List<Transfer> transfers) {
        Cues cues = new Cues();
        int actor = before.currentPlayer();
        PlayerState was = before.player(actor);
        PlayerState now = after.player(actor);
        boolean bought = transfers.stream().anyMatch(t -> t.piece() == Piece.CARD && t.to() instanceof Place.Bonus);
        boolean reserved = transfers.stream().anyMatch(t -> t.to() instanceof Place.Reserved);
        boolean fromDisplay = transfers.stream().anyMatch(t -> t.from() instanceof Place.Display
                && (t.to() instanceof Place.Bonus || t.to() instanceof Place.Reserved));
        boolean tookTokens = transfers.stream().anyMatch(t -> t.piece() == Piece.TOKEN && t.from() instanceof Place.Bank);
        boolean returnedTokens = transfers.stream().anyMatch(t -> t.piece() == Piece.TOKEN && t.to() instanceof Place.Bank);

        if (bought) {
            cues.add(SoundEffect.BUY, 0);
        }
        if (reserved) {
            cues.add(SoundEffect.RESERVE, 0);
            if (now.tokens().get(Gem.GOLD) > was.tokens().get(Gem.GOLD)) {
                cues.add(SoundEffect.GOLD, 0.18);
            }
        }
        if (tookTokens && !reserved) {
            cues.add(SoundEffect.TOKENS, 0);
        } else if (returnedTokens && !bought) {
            cues.add(SoundEffect.TOKENS, 0.25);
        }
        if (fromDisplay) {
            cues.add(SoundEffect.CARD_DEAL, 0.4);
        }
        if (!Objects.equals(before.garrisons(), after.garrisons())) {
            cues.add(SoundEffect.STRONGHOLD, 0.25);
        }
        if (now.patrons().size() > was.patrons().size() || now.posts().size() > was.posts().size()) {
            cues.add(SoundEffect.HONOUR, 0.45);
        }
        if (!before.isFinalRound() && after.isFinalRound() && !after.isGameOver()) {
            cues.add(SoundEffect.FINAL_ROUND, 0.7);
        }
        return cues.list;
    }

    /** The sounds of one duel move. */
    static List<Cue> duel(DuelState before, DuelState after) {
        Cues cues = new Cues();
        int actor = before.currentPlayer();
        DuelPlayer was = before.player(actor);
        DuelPlayer now = after.player(actor);
        long boardBefore = before.board().stream().filter(Objects::nonNull).count();
        long boardAfter = after.board().stream().filter(Objects::nonNull).count();

        boolean bought = now.cards().size() > was.cards().size()
                || now.counterfeiters().size() > was.counterfeiters().size();
        boolean reserved = now.reserved().size() > was.reserved().size();
        if (boardAfter > boardBefore) {
            cues.add(SoundEffect.REFILL, 0);
        }
        if (bought) {
            cues.add(SoundEffect.BUY, 0);
        }
        if (reserved) {
            cues.add(SoundEffect.RESERVE, 0);
            cues.add(SoundEffect.GOLD, 0.18);
        } else if (boardAfter < boardBefore || now.tokens().total() > was.tokens().total()) {
            cues.add(SoundEffect.TOKENS, 0);
        } else if (now.tokens().total() < was.tokens().total() && !bought) {
            cues.add(SoundEffect.TOKENS, 0.1);
        }
        for (int seat = 0; seat < 2; seat++) {
            if (after.player(seat).privileges() != before.player(seat).privileges()) {
                cues.add(SoundEffect.PRIVILEGE, 0.12);
            }
        }
        if (now.royals().size() > was.royals().size()) {
            cues.add(SoundEffect.HONOUR, 0.3);
        }
        return cues.list;
    }

    /**
     * The sound for the end of a game: defeat only when exactly one person plays here and did not
     * win; a victory among friends at one screen is cheered either way.
     */
    static SoundEffect ending(List<Seat> seats, List<Integer> winners) {
        List<Integer> people = new ArrayList<>();
        for (int i = 0; i < seats.size(); i++) {
            if (seats.get(i).kind() == SeatKind.LOCAL_HUMAN) {
                people.add(i);
            }
        }
        return people.size() == 1 && !winners.contains(people.getFirst()) ? SoundEffect.DEFEAT : SoundEffect.VICTORY;
    }

    /** Sounds in order, each at most once per move. */
    private static final class Cues {
        final List<Cue> list = new ArrayList<>();

        void add(SoundEffect effect, double delay) {
            if (list.stream().noneMatch(c -> c.effect() == effect)) {
                list.add(new Cue(effect, delay));
            }
        }
    }
}
