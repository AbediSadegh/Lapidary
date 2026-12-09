package dev.lapidary.audio;

/**
 * The moods of the background music. Each fixes a key, a tempo, the chord progressions to wander
 * between and the instrument that carries the melody; the notes themselves are composed while the
 * music plays.
 */
public enum MusicTheme {

    /** Menus and lobbies: slow and open, in D major with chimes. */
    MENU(66, 2, 62, new int[] {0, 2, 4, 5, 7, 9, 11}, Lead.CHIME, 0.34, false,
            new int[][] {{0, 4, 5, 3}, {0, 3, 0, 4}, {5, 3, 0, 4}, {0, 2, 3, 4}}),
    /** The classic table: an unhurried market in A dorian with a marimba. */
    TABLE(84, 1, 57, new int[] {0, 2, 3, 5, 7, 9, 10}, Lead.MALLET, 0.5, true,
            new int[][] {{0, 3, 0, 6}, {0, 2, 3, 0}, {0, 6, 3, 3}, {3, 6, 0, 0}}),
    /** The duel: a tenser pulse in E minor with plucked strings. */
    DUEL(100, 1, 52, new int[] {0, 2, 3, 5, 7, 8, 10}, Lead.PLUCK, 0.6, true,
            new int[][] {{0, 5, 2, 6}, {0, 3, 5, 4}, {0, 6, 5, 6}, {0, 0, 3, 4}});

    /** The instrument that plays the melody. */
    enum Lead { CHIME, MALLET, PLUCK }

    final int tempo;
    final int barsPerChord;
    final int tonic;
    final int[] scale;
    final Lead lead;
    final double density;
    final boolean rhythm;
    final int[][] progressions;

    /**
     * @param tempo        beats per minute
     * @param barsPerChord how long each chord lasts
     * @param tonic        the key's home note (MIDI)
     * @param scale        the mode, as semitones above the tonic
     * @param density      how busy the melody is, 0 to 1
     * @param rhythm       whether a shaker keeps time in the busier passages
     * @param progressions chord loops as scale degrees, 0 being the tonic chord
     */
    MusicTheme(int tempo, int barsPerChord, int tonic, int[] scale, Lead lead, double density, boolean rhythm,
               int[][] progressions) {
        this.tempo = tempo;
        this.barsPerChord = barsPerChord;
        this.tonic = tonic;
        this.scale = scale;
        this.lead = lead;
        this.density = density;
        this.rhythm = rhythm;
        this.progressions = progressions;
    }

    /** The MIDI note of a scale degree; degrees beyond the scale continue into higher octaves. */
    int note(int degree) {
        int octave = Math.floorDiv(degree, scale.length);
        return tonic + 12 * octave + scale[Math.floorMod(degree, scale.length)];
    }
}
