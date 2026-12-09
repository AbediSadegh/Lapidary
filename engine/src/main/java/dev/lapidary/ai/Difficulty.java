package dev.lapidary.ai;

/** How strongly a computer player plays. */
public enum Difficulty {
    /** Picks loosely among decent moves. */
    EASY("Easy"),
    /** Plays the best-looking move for itself right now. */
    NORMAL("Normal"),
    /** Looks ahead through the opponents' replies and its own next move. */
    HARD("Hard");

    private final String label;

    Difficulty(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    @Override
    public String toString() {
        return label;
    }
}
