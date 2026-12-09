package dev.lapidary.audio;

/**
 * Shared sound arithmetic. Every sound in the game is computed while it plays, so the game ships
 * no audio files: these are the building blocks the instruments use.
 */
final class Synth {

    /** Frames per second of everything the game plays. */
    static final int RATE = 44_100;

    private static final int TABLE_SIZE = 4096;
    private static final float[] SINE = new float[TABLE_SIZE + 1];

    static {
        for (int i = 0; i <= TABLE_SIZE; i++) {
            SINE[i] = (float) Math.sin(2 * Math.PI * i / TABLE_SIZE);
        }
    }

    private Synth() {
    }

    /** Whole frames in {@code seconds}. */
    static int frames(double seconds) {
        return (int) Math.round(seconds * RATE);
    }

    /** The frequency of a MIDI note number; 69 is the A at 440 Hz, 60 is middle C. */
    static double hz(double midi) {
        return 440 * Math.pow(2, (midi - 69) / 12);
    }

    /** {@code sin(2π·cycles)} by table lookup: fast enough to run for every voice and frame. */
    static double sin(double cycles) {
        double position = (cycles - Math.floor(cycles)) * TABLE_SIZE;
        int index = (int) position;
        double fraction = position - index;
        return SINE[index] + (SINE[index + 1] - SINE[index]) * fraction;
    }

    /** The per-frame factor that makes a level fall to 1/e in {@code seconds}; 1 for "never". */
    static double decayFactor(double seconds) {
        return Double.isInfinite(seconds) || seconds <= 0 ? 1 : Math.exp(-1 / (seconds * RATE));
    }

    /** The coefficient of a one-pole low-pass filter with the given cut-off. */
    static double lowPass(double cutoffHz) {
        return 1 - Math.exp(-2 * Math.PI * Math.min(cutoffHz, RATE * 0.45) / RATE);
    }

    /**
     * Bends loud peaks smoothly instead of clipping them: unchanged up to the knee, then
     * approaching but never passing full scale.
     */
    static double limit(double x) {
        double knee = 0.6;
        double magnitude = Math.abs(x);
        if (magnitude <= knee) {
            return x;
        }
        double bent = knee + (1 - knee) * Math.tanh((magnitude - knee) / (1 - knee));
        return Math.copySign(bent, x);
    }
}
