package dev.lapidary.audio;

import dev.lapidary.audio.Voice.Tone.Partial;
import dev.lapidary.audio.Voice.Tone;

/** The game's instruments, shared by the sound effects and the music. Pitches are MIDI note numbers. */
final class Instruments {

    private Instruments() {
    }

    /** A wooden bar struck with a soft mallet. */
    static Voice mallet(double note, double delay, double gain, double pan, double ring) {
        return new Tone(Synth.hz(note), delay, gain, pan, 0.002, 0, ring, 0,
                new Partial(1, 1, ring * 0.5), new Partial(3.93, 0.28, 0.09), new Partial(9.2, 0.07, 0.025));
    }

    /** A soft glassy chime. */
    static Voice chime(double note, double delay, double gain, double pan, double ring) {
        return new Tone(Synth.hz(note), delay, gain, pan, 0.003, 0, ring, 0,
                new Partial(1, 1, ring * 0.45), new Partial(2.01, 0.22, ring * 0.25),
                new Partial(2.76, 0.18, 0.12), new Partial(5.4, 0.07, 0.04));
    }

    /** A metallic bell. */
    static Voice bell(double note, double delay, double gain, double pan, double ring) {
        return new Voice.Bell(Synth.hz(note), delay, gain, pan, 3.5, 1.6, ring * 0.45, ring);
    }

    /** A plucked string. */
    static Voice pluck(double note, double delay, double gain, double pan, double seconds, long seed) {
        return new Voice.Pluck(Synth.hz(note), delay, gain, pan, 0.55, 0.996, seconds, seed);
    }

    /** A warm sustained pad note for chords: two detuned voices and soft overtones. */
    static Voice pad(double note, double delay, double gain, double pan, double attack, double hold, double release) {
        return new Tone(Synth.hz(note), delay, gain, pan, attack, hold, release, 0.0025,
                new Partial(1, 0.6, Double.POSITIVE_INFINITY), new Partial(1.0035, 0.45, Double.POSITIVE_INFINITY),
                new Partial(2, 0.16, 5), new Partial(3, 0.05, 3));
    }

    /** A round bass note. */
    static Voice bass(double note, double delay, double gain, double pan, double seconds) {
        return new Tone(Synth.hz(note), delay, gain, pan, 0.008, 0, seconds, 0,
                new Partial(1, 1, seconds * 0.8), new Partial(2, 0.32, seconds * 0.35), new Partial(3, 0.08, 0.2));
    }

    /** One clay chip striking another: a bright click with a short ring. */
    static Voice[] chip(double delay, double gain, double pan, double pitch, long seed) {
        return new Voice[] {
                new Voice.Noise(delay, gain * 2.6, pan, 9000, 6000, 1800, 0.0005, 0.006, 0.05, seed),
                new Tone(1850 * pitch, delay, gain * 0.32, pan, 0.0005, 0, 0.06, 0,
                        new Partial(1, 1, 0.012), new Partial(2.32, 0.5, 0.008), new Partial(3.9, 0.25, 0.005)),
        };
    }

    /** Air moving past a card: noise whose brightness rises and falls. */
    static Voice swish(double delay, double gain, double pan, double seconds, long seed) {
        return new Voice.Noise(delay, gain * 3.2, pan, 900, 5200, 350, seconds * 0.4, seconds * 0.25, seconds, seed);
    }

    /** A soft shaker tick for rhythm. */
    static Voice shaker(double delay, double gain, double pan, long seed) {
        return new Voice.Noise(delay, gain * 3, pan, 12000, 9000, 4500, 0.006, 0.025, 0.09, seed);
    }

    /** A low, muffled thump. */
    static Voice[] thump(double note, double delay, double gain, double pan, long seed) {
        return new Voice[] {
                new Voice.Noise(delay, gain * 3, pan, 500, 200, 0, 0.001, 0.05, 0.25, seed),
                new Tone(Synth.hz(note), delay, gain * 0.9, pan, 0.002, 0, 0.35, 0,
                        new Partial(1, 1, 0.12), new Partial(1.5, 0.4, 0.06), new Partial(2.1, 0.2, 0.04)),
        };
    }
}
