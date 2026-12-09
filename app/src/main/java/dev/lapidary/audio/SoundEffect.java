package dev.lapidary.audio;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

import static dev.lapidary.audio.Instruments.bell;
import static dev.lapidary.audio.Instruments.chime;
import static dev.lapidary.audio.Instruments.chip;
import static dev.lapidary.audio.Instruments.mallet;
import static dev.lapidary.audio.Instruments.pad;
import static dev.lapidary.audio.Instruments.pluck;
import static dev.lapidary.audio.Instruments.swish;
import static dev.lapidary.audio.Instruments.thump;

/**
 * The game's sound effects. Each playing is composed afresh with small random differences in
 * pitch, timing and placement, so repeated sounds never feel mechanical.
 */
public enum SoundEffect {

    /** A button press. */
    CLICK,
    /** Picking a gem or token before taking it. */
    SELECT,
    /** Tokens moving: taken, paid or returned. */
    TOKENS,
    /** A new card turned face up. */
    CARD_DEAL,
    /** A card bought. */
    BUY,
    /** A card reserved. */
    RESERVE,
    /** A gold token gained. */
    GOLD,
    /** A patron, royal or city joins a player, or a trading post opens. */
    HONOUR,
    /** A privilege scroll changes hands. */
    PRIVILEGE,
    /** The board refilled from the bag. */
    REFILL,
    /** A stronghold placed, moved or removed. */
    STRONGHOLD,
    /** It is now your turn. */
    YOUR_TURN,
    /** A move that is not allowed. */
    DENIED,
    /** The last round begins. */
    FINAL_ROUND,
    /** You won. */
    VICTORY,
    /** Someone else won. */
    DEFEAT;

    /** The voices of one playing. */
    List<Voice> voices(SplittableRandom random) {
        Score s = new Score(random);
        switch (this) {
            case CLICK -> {
                s.add(new Voice.Noise(0, 0.5, 0, 7000, 3500, 1500, 0.0008, 0.004, 0.03, random.nextLong()));
                s.add(chime(91 + s.jitter(0.3), 0, 0.07, 0, 0.06));
            }
            case SELECT -> {
                s.add(chime(86 + s.jitter(0.5), 0, 0.16, s.pan(0.2), 0.35));
                s.add(chip(0, 0.14, 0, 1.2, random.nextLong()));
            }
            case TOKENS -> {
                int clicks = 2 + random.nextInt(2);
                double time = 0;
                for (int i = 0; i < clicks; i++) {
                    s.add(chip(time, 0.42 - i * 0.06, s.pan(0.35), 0.92 + random.nextDouble() * 0.2, random.nextLong()));
                    time += 0.035 + random.nextDouble() * 0.035;
                }
            }
            case CARD_DEAL -> {
                s.add(swish(0, 0.24, s.pan(0.3), 0.2, random.nextLong()));
                s.add(new Voice.Noise(0.15, 0.22, 0, 6000, 4000, 2500, 0.0008, 0.008, 0.03, random.nextLong()));
            }
            case BUY -> {
                s.add(swish(0, 0.16, -0.2, 0.18, random.nextLong()));
                double[] notes = {79, 84, 88};
                for (int i = 0; i < notes.length; i++) {
                    s.add(mallet(notes[i], 0.05 + i * 0.07, 0.3, -0.25 + i * 0.25, 1.0));
                }
                s.add(chime(96, 0.26, 0.07, 0.3, 0.8));
            }
            case RESERVE -> {
                s.add(swish(0, 0.22, s.pan(0.2), 0.24, random.nextLong()));
                s.add(mallet(67, 0.09, 0.3, -0.1, 0.9));
                s.add(mallet(74, 0.17, 0.2, 0.1, 0.8));
            }
            case GOLD -> {
                s.add(bell(96 + s.jitter(0.2), 0, 0.18, -0.15, 0.9));
                s.add(bell(100 + s.jitter(0.2), 0.06, 0.14, 0.15, 0.9));
                s.add(chip(0, 0.15, 0, 1.4, random.nextLong()));
            }
            case HONOUR -> {
                double[] notes = {72, 76, 79, 84};
                for (int i = 0; i < notes.length; i++) {
                    s.add(chime(notes[i], i * 0.09, 0.2, -0.3 + i * 0.2, 1.5));
                }
                for (double note : new double[] {60, 64, 67}) {
                    s.add(pad(note, 0.02, 0.07, 0, 0.05, 0.5, 1.3));
                }
                s.add(bell(96, 0.42, 0.05, 0.4, 1.2));
                s.add(bell(100, 0.5, 0.04, -0.4, 1.2));
            }
            case PRIVILEGE -> {
                s.add(new Voice.Noise(0, 0.55, -0.2, 2600, 1800, 500, 0.02, 0.05, 0.14, random.nextLong()));
                s.add(new Voice.Noise(0.1, 0.45, 0.2, 2800, 1600, 500, 0.015, 0.05, 0.13, random.nextLong()));
                s.add(chime(86, 0.2, 0.12, 0, 0.7));
            }
            case REFILL -> {
                double time = 0;
                for (int i = 0; i < 6; i++) {
                    s.add(chip(time, 0.22 + random.nextDouble() * 0.12, s.pan(0.6), 0.85 + random.nextDouble() * 0.3,
                            random.nextLong()));
                    time += 0.03 + random.nextDouble() * 0.06;
                }
                s.add(swish(0, 0.2, 0, 0.35, random.nextLong()));
            }
            case STRONGHOLD -> {
                s.add(thump(43, 0, 0.4, s.pan(0.2), random.nextLong()));
                s.add(mallet(55, 0.02, 0.18, 0, 0.5));
            }
            case YOUR_TURN -> {
                s.add(chime(79, 0, 0.22, -0.15, 1.1));
                s.add(chime(84, 0.14, 0.22, 0.15, 1.3));
            }
            case DENIED -> {
                s.add(mallet(52, 0, 0.3, 0, 0.3));
                s.add(mallet(53, 0.005, 0.22, 0, 0.3));
                s.add(mallet(47, 0.13, 0.28, 0, 0.35));
            }
            case FINAL_ROUND -> {
                s.add(new Voice.Bell(Synth.hz(43), 0, 0.42, 0, 1.4, 3.2, 1.2, 3.0));
                s.add(new Voice.Bell(Synth.hz(55), 0.01, 0.16, 0, 2.01, 1.4, 1.0, 2.5));
                double[] notes = {67, 71, 74};
                for (int i = 0; i < notes.length; i++) {
                    s.add(chime(notes[i], 0.35 + i * 0.12, 0.13, -0.3 + i * 0.3, 1.2));
                }
            }
            case VICTORY -> {
                double[] notes = {72, 76, 79, 84};
                for (int i = 0; i < notes.length; i++) {
                    s.add(pluck(notes[i], i * 0.12, 0.3, -0.3 + i * 0.2, 1.4, random.nextLong()));
                    s.add(chime(notes[i] + 12, i * 0.12, 0.1, 0.3 - i * 0.2, 1.0));
                }
                for (double note : new double[] {60, 64, 67, 72}) {
                    s.add(pad(note, 0.5, 0.08, 0, 0.1, 1.2, 1.6));
                }
                for (int i = 0; i < 5; i++) {
                    s.add(bell(91 + 5 * random.nextInt(3), 0.6 + random.nextDouble() * 0.9, 0.05, s.pan(0.8), 1.2));
                }
            }
            case DEFEAT -> {
                double[] notes = {69, 65, 62, 57};
                for (int i = 0; i < notes.length; i++) {
                    s.add(mallet(notes[i], i * 0.24, 0.26, 0.2 - i * 0.13, 1.3));
                }
                for (double note : new double[] {50, 53, 57}) {
                    s.add(pad(note, 0.1, 0.06, 0, 0.2, 0.8, 1.4));
                }
            }
            default -> throw new AssertionError(this);
        }
        return s.voices;
    }

    /** Collects the voices of one playing. */
    private static final class Score {
        final List<Voice> voices = new ArrayList<>();
        private final SplittableRandom random;

        Score(SplittableRandom random) {
            this.random = random;
        }

        void add(Voice voice) {
            voices.add(voice);
        }

        void add(Voice[] parts) {
            voices.addAll(Arrays.asList(parts));
        }

        /** A random offset of up to ± {@code semitones}. */
        double jitter(double semitones) {
            return (random.nextDouble() * 2 - 1) * semitones;
        }

        /** A random position of up to ± {@code width}. */
        double pan(double width) {
            return (random.nextDouble() * 2 - 1) * width;
        }
    }
}
