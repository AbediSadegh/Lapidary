package dev.lapidary.profile;

import dev.lapidary.session.GameMode.Family;

import java.util.Objects;

/**
 * The player's record against others, kept separately for the classic game and the duel. Only
 * games with exactly one person at this computer count, so hot-seat games between friends do not
 * blur anyone's record.
 */
public record Statistics(Tally classic, Tally duel) {

    public static final Statistics NONE = new Statistics(Tally.NONE, Tally.NONE);

    public Statistics {
        Objects.requireNonNull(classic);
        Objects.requireNonNull(duel);
    }

    public Tally of(Family family) {
        return family == Family.CLASSIC ? classic : duel;
    }

    public Statistics with(Family family, Tally tally) {
        return family == Family.CLASSIC ? new Statistics(tally, duel) : new Statistics(classic, tally);
    }

    /**
     * One family's record.
     *
     * @param played     finished games
     * @param won        games won, shared victories included
     * @param bestScore  the most prestige in one game
     * @param fastestWin the shortest win, in rounds (classic) or turns (duel); 0 before the first win
     * @param streak     wins in a row up to the last game
     * @param bestStreak the longest run of wins
     */
    public record Tally(int played, int won, int bestScore, int fastestWin, int streak, int bestStreak) {

        public static final Tally NONE = new Tally(0, 0, 0, 0, 0, 0);

        /** The record after one more finished game. */
        public Tally after(boolean win, int score, int length) {
            int newStreak = win ? streak + 1 : 0;
            int fastest = win && (fastestWin == 0 || length < fastestWin) ? length : fastestWin;
            return new Tally(played + 1, won + (win ? 1 : 0), Math.max(bestScore, score), fastest,
                    newStreak, Math.max(bestStreak, newStreak));
        }

        /** Wins as a whole percentage of games played; 0 before any game. */
        public int winPercent() {
            return played == 0 ? 0 : (int) Math.round(100.0 * won / played);
        }
    }
}
