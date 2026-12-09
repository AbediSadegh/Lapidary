package dev.lapidary.audio;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Background music composed while it plays, so it never repeats exactly. It wanders through the
 * theme's chord progressions with a soft pad and a bass line; a melody is built from a one-bar
 * motif that follows the chords and changes a little every few bars, and an echo gives it space.
 * Passages alternate between calmer and fuller arrangements. The same theme and seed always give
 * the same music.
 */
final class MusicGenerator {

    private static final int STEPS_PER_BEAT = 2;
    private static final int STEPS_PER_BAR = 4 * STEPS_PER_BEAT;
    private static final double ECHO_FEEDBACK = 0.36;
    private static final double ECHO_LEVEL = 0.34;

    private final MusicTheme theme;
    private final SplittableRandom random;
    private final int stepFrames;
    private final List<Voice> dry = new ArrayList<>();
    private final List<Voice> echoed = new ArrayList<>();
    private final float[] echoLeft;
    private final float[] echoRight;
    private int echoPosition;
    private float[] sendLeft = new float[0];
    private float[] sendRight = new float[0];

    private long time;
    private long nextStep;
    private long step;

    private int[] progression;
    private int chordIndex = -1;
    private int chord;
    private final int[] motif = new int[STEPS_PER_BAR];
    private int intensity;

    MusicGenerator(MusicTheme theme, long seed) {
        this.theme = theme;
        this.random = new SplittableRandom(seed);
        this.stepFrames = (int) Math.round(Synth.RATE * 60.0 / theme.tempo / STEPS_PER_BEAT);
        this.echoLeft = new float[stepFrames * 3];
        this.echoRight = new float[stepFrames * 3];
        this.progression = theme.progressions[random.nextInt(theme.progressions.length)];
        newMotif();
    }

    MusicTheme theme() {
        return theme;
    }

    /** Adds the next {@code frames} frames of music into the buffers, from index 0. */
    void render(float[] left, float[] right, int frames) {
        long end = time + frames;
        while (nextStep < end) {
            compose((int) (nextStep - time));
            nextStep += stepFrames;
            step++;
        }
        if (sendLeft.length < frames) {
            sendLeft = new float[frames];
            sendRight = new float[frames];
        }
        Arrays.fill(sendLeft, 0, frames, 0);
        Arrays.fill(sendRight, 0, frames, 0);
        mixAll(dry, left, right, frames);
        mixAll(echoed, sendLeft, sendRight, frames);
        // A ping-pong echo: each repeat crosses to the other side and grows quieter.
        for (int i = 0; i < frames; i++) {
            float delayedLeft = echoLeft[echoPosition];
            float delayedRight = echoRight[echoPosition];
            echoLeft[echoPosition] = (float) (sendLeft[i] + ECHO_FEEDBACK * delayedRight);
            echoRight[echoPosition] = (float) (sendRight[i] + ECHO_FEEDBACK * delayedLeft);
            left[i] += (float) (sendLeft[i] + ECHO_LEVEL * delayedLeft);
            right[i] += (float) (sendRight[i] + ECHO_LEVEL * delayedRight);
            echoPosition = echoPosition + 1 == echoLeft.length ? 0 : echoPosition + 1;
        }
        time = end;
    }

    /** Voices still sounding; for tests. */
    int activeVoices() {
        return dry.size() + echoed.size();
    }

    private static void mixAll(List<Voice> voices, float[] left, float[] right, int frames) {
        for (Iterator<Voice> it = voices.iterator(); it.hasNext(); ) {
            if (!it.next().mix(left, right, 0, frames)) {
                it.remove();
            }
        }
    }

    // ------------------------------------------------------------------ composing

    /** Decides what starts on the current step, {@code offset} frames into the block. */
    private void compose(int offset) {
        int inBar = (int) (step % STEPS_PER_BAR);
        long bar = step / STEPS_PER_BAR;
        if (inBar == 0) {
            if (bar % 8 == 0) {
                chooseIntensity(bar);
            }
            if (bar % theme.barsPerChord == 0) {
                nextChord();
                playChord(offset);
            }
            if (bar > 0 && bar % 4 == 0) {
                varyMotif();
            }
            playBass(offset, 1.0, theme == MusicTheme.MENU ? STEPS_PER_BAR * theme.barsPerChord : STEPS_PER_BAR / 2);
            if (random.nextDouble() < (theme == MusicTheme.MENU ? 0.45 : 0.2)) {
                playSparkle(offset + stepFrames * random.nextInt(STEPS_PER_BAR));
            }
        } else if (theme != MusicTheme.MENU && inBar == STEPS_PER_BAR / 2) {
            playBass(offset, 0.7, STEPS_PER_BAR / 2);
        } else if (theme == MusicTheme.DUEL && inBar == STEPS_PER_BAR - 1 && intensity > 0) {
            playBass(offset, 0.45, 1);
        }
        if (theme.rhythm && intensity == 2) {
            double accent = inBar % STEPS_PER_BEAT == 0 ? 1 : 0.55;
            add(dry, Instruments.shaker(humanize(), 0.05 * accent, 0.35, random.nextLong()), offset);
        }
        int tone = motif[inBar];
        boolean melody = intensity > 0 || random.nextDouble() < 0.35;
        if (tone >= 0 && melody) {
            playLead(offset, tone);
        }
    }

    private void chooseIntensity(long bar) {
        if (bar == 0) {
            intensity = 0;
            return;
        }
        double roll = random.nextDouble();
        if (theme == MusicTheme.MENU) {
            intensity = roll < 0.3 ? 0 : 1;
        } else {
            intensity = roll < 0.2 ? 0 : roll < 0.6 ? 1 : 2;
        }
    }

    private void nextChord() {
        chordIndex++;
        if (chordIndex >= progression.length) {
            chordIndex = 0;
            int[] previous = progression;
            for (int tries = 0; tries < 3 && progression == previous; tries++) {
                progression = theme.progressions[random.nextInt(theme.progressions.length)];
            }
        }
        chord = progression[chordIndex];
    }

    private void playChord(int offset) {
        double chordSeconds = (double) stepFrames * STEPS_PER_BAR * theme.barsPerChord / Synth.RATE;
        double attack = theme == MusicTheme.MENU ? 1.1 : 0.6;
        double[] pans = {-0.45, 0, 0.45};
        for (int i = 0; i < 3; i++) {
            int note = within(theme.note(chord + 2 * i), theme.tonic - 2, theme.tonic + 10);
            add(dry, Instruments.pad(note, 0, 0.05, pans[i], attack, Math.max(0, chordSeconds - attack), 1.5), offset);
        }
    }

    private void playBass(int offset, double weight, int steps) {
        int note = within(theme.note(chord), theme.tonic - 14, theme.tonic - 2);
        double seconds = Math.max(0.25, (double) stepFrames * steps / Synth.RATE);
        add(dry, Instruments.bass(note, humanize(), 0.2 * weight, -0.05, seconds), offset);
    }

    private void playLead(int offset, int tone) {
        List<Integer> pool = melodyNotes();
        int note = pool.get(Math.min(tone, pool.size() - 1));
        if (random.nextDouble() < 0.12) {
            note = scaleNoteAbove(note); // a passing note for colour
        }
        double velocity = 0.8 + 0.2 * random.nextDouble();
        double pan = (random.nextDouble() * 2 - 1) * 0.3;
        double delay = humanize();
        add(echoed, switch (theme.lead) {
            case CHIME -> Instruments.chime(note, delay, 0.15 * velocity, pan, 1.6);
            case MALLET -> Instruments.mallet(note, delay, 0.22 * velocity, pan, 1.1);
            case PLUCK -> Instruments.pluck(note, delay, 0.22 * velocity, pan, 0.9, random.nextLong());
        }, offset);
        if (intensity == 2 && random.nextDouble() < 0.25) {
            add(echoed, Instruments.chime(note + 12, delay + 0.01, 0.05, -pan, 0.9), offset);
        }
    }

    private void playSparkle(int offset) {
        List<Integer> pool = melodyNotes();
        int note = pool.get(pool.size() - 1 - random.nextInt(Math.min(3, pool.size()))) + 12;
        add(echoed, Instruments.bell(note, 0, 0.035, (random.nextDouble() * 2 - 1) * 0.7, 1.6), offset);
    }

    /** The current chord's notes across the melody's range, lowest first. */
    private List<Integer> melodyNotes() {
        int low = theme.tonic + 10;
        int high = theme.tonic + 27;
        List<Integer> notes = new ArrayList<>();
        for (int degree = chord - 14; degree <= chord + 28; degree += 2) {
            int offsetInChord = Math.floorMod(degree - chord, 7);
            if (offsetInChord == 0 || offsetInChord == 2 || offsetInChord == 4) {
                int note = theme.note(degree);
                if (note >= low && note <= high && !notes.contains(note)) {
                    notes.add(note);
                }
            }
        }
        notes.sort(null);
        return notes;
    }

    private int scaleNoteAbove(int note) {
        for (int degree = -14; degree < 35; degree++) {
            int candidate = theme.note(degree);
            if (candidate > note) {
                return candidate;
            }
        }
        return note;
    }

    private void newMotif() {
        int value = 2 + random.nextInt(3);
        for (int i = 0; i < STEPS_PER_BAR; i++) {
            double chance = theme.density * (i % STEPS_PER_BEAT == 0 ? 1.0 : 0.6) * (i == 0 ? 1.4 : 1);
            if (random.nextDouble() < chance) {
                motif[i] = value;
                value = Math.clamp(value + random.nextInt(5) - 2, 0, 7);
            } else {
                motif[i] = -1;
            }
        }
    }

    private void varyMotif() {
        if (random.nextDouble() < 0.22) {
            newMotif();
            return;
        }
        int changes = 1 + random.nextInt(2);
        for (int c = 0; c < changes; c++) {
            int i = random.nextInt(STEPS_PER_BAR);
            if (motif[i] < 0) {
                motif[i] = 1 + random.nextInt(6);
            } else if (random.nextDouble() < 0.3) {
                motif[i] = -1;
            } else {
                motif[i] = Math.clamp(motif[i] + (random.nextBoolean() ? 1 : -1), 0, 7);
            }
        }
    }

    /** A few milliseconds of looseness, so the music does not sound machine-tight. */
    private double humanize() {
        return random.nextDouble() * 0.008;
    }

    private static void add(List<Voice> voices, Voice voice, int offset) {
        voices.add(voice.later(offset));
    }

    /** Moves a note by octaves until it lies in [low, high]. */
    private static int within(int note, int low, int high) {
        int n = note;
        while (n > high) {
            n -= 12;
        }
        while (n < low) {
            n += 12;
        }
        return n;
    }
}
