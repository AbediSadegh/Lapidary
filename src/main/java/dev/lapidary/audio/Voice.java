package dev.lapidary.audio;

import java.util.SplittableRandom;

/**
 * Something that sounds for a while: a note or a noise. Voices compute their samples as they are
 * played, so starting one costs nothing up front and long notes never stall the audio thread.
 * A voice is used by one thread only.
 */
abstract class Voice {

    private int wait;
    private final float left;
    private final float right;

    /**
     * @param delay seconds before the voice starts sounding
     * @param gain  loudness; 1 is full scale
     * @param pan   -1 for the left speaker only, 0 for the middle, 1 for the right only
     */
    Voice(double delay, double gain, double pan) {
        this.wait = Math.max(0, Synth.frames(delay));
        double p = Math.clamp(pan, -1, 1);
        this.left = (float) (gain * Math.min(1, 1 - p));
        this.right = (float) (gain * Math.min(1, 1 + p));
    }

    /** Postpones the start by {@code frames} more frames. */
    final Voice later(int frames) {
        wait += frames;
        return this;
    }

    /**
     * Adds the next {@code frames} samples into both channels, from {@code offset}.
     *
     * @return false once the voice has finished
     */
    final boolean mix(float[] l, float[] r, int offset, int frames) {
        int start = offset;
        int end = offset + frames;
        if (wait > 0) {
            int skip = Math.min(wait, frames);
            wait -= skip;
            start += skip;
        }
        for (int i = start; i < end; i++) {
            if (finished()) {
                return false;
            }
            float sample = (float) next();
            l[i] += sample * left;
            r[i] += sample * right;
        }
        return !finished();
    }

    /** The next mono sample, roughly within -1 and 1. */
    abstract double next();

    abstract boolean finished();

    // ------------------------------------------------------------------ instruments

    /**
     * An additive tone: a few sine partials, each fading at its own rate, under an
     * attack-hold-release envelope. Pads, mallets, bass and soft bells are all tones.
     */
    static final class Tone extends Voice {

        /** One partial: a multiple of the fundamental, its level and how fast it fades (seconds to 1/e). */
        record Partial(double ratio, double level, double decay) {
        }

        private final double[] increments;
        private final double[] phases;
        private final double[] levels;
        private final double[] decays;
        private final int attack;
        private final int hold;
        private final int release;
        private final double vibratoIncrement;
        private final double vibratoDepth;
        private double vibratoPhase;
        private int t;

        /**
         * @param attack   seconds to reach full level
         * @param hold     seconds at full level (partials still fade)
         * @param release  seconds to fall to silence afterwards
         * @param vibrato  relative pitch wobble, for example 0.002, or 0 for none
         */
        Tone(double freq, double delay, double gain, double pan, double attack, double hold, double release,
             double vibrato, Partial... partials) {
            super(delay, gain, pan);
            int n = partials.length;
            increments = new double[n];
            phases = new double[n];
            levels = new double[n];
            decays = new double[n];
            for (int i = 0; i < n; i++) {
                double f = freq * partials[i].ratio();
                increments[i] = f / Synth.RATE;
                // Partials above the highest frequency the output can carry would alias: drop them.
                levels[i] = f < Synth.RATE * 0.45 ? partials[i].level() : 0;
                decays[i] = Synth.decayFactor(partials[i].decay());
                phases[i] = i * 0.13; // spread the starting phases so partials do not all peak together
            }
            this.attack = Math.max(1, Synth.frames(attack));
            this.hold = Math.max(0, Synth.frames(hold));
            this.release = Math.max(1, Synth.frames(release));
            this.vibratoDepth = vibrato;
            this.vibratoIncrement = 5.2 / Synth.RATE;
        }

        @Override
        double next() {
            double envelope;
            if (t < attack) {
                envelope = (double) t / attack;
            } else if (t < attack + hold) {
                envelope = 1;
            } else {
                envelope = 1 - (double) (t - attack - hold) / release;
            }
            double bend = 1;
            if (vibratoDepth != 0) {
                bend += vibratoDepth * Synth.sin(vibratoPhase);
                vibratoPhase += vibratoIncrement;
            }
            double sum = 0;
            for (int i = 0; i < levels.length; i++) {
                if (levels[i] == 0) {
                    continue;
                }
                sum += levels[i] * Synth.sin(phases[i]);
                phases[i] += increments[i] * bend;
                if (phases[i] >= 1) {
                    phases[i] -= 1;
                }
                levels[i] *= decays[i];
            }
            t++;
            return sum * envelope;
        }

        @Override
        boolean finished() {
            return t >= attack + hold + release;
        }
    }

    /**
     * A struck metal bell made by frequency modulation: a carrier whose tone is bent by a second,
     * inharmonic oscillator. The bending fades faster than the note, so the strike is bright and
     * the ring is pure.
     */
    static final class Bell extends Voice {

        private static final int ATTACK = Synth.frames(0.002);
        private static final int FADE = Synth.frames(0.03);

        private final double carrierIncrement;
        private final double modulatorIncrement;
        private final double indexFactor;
        private final double levelFactor;
        private final int length;
        private double carrierPhase;
        private double modulatorPhase;
        private double index;
        private double level = 1;
        private int t;

        /**
         * @param ratio     modulator frequency over carrier frequency; non-integers sound metallic
         * @param index     brightness of the strike
         * @param ring      seconds for the note to fall to 1/e
         * @param seconds   total length
         */
        Bell(double freq, double delay, double gain, double pan, double ratio, double index, double ring,
             double seconds) {
            super(delay, gain, pan);
            carrierIncrement = freq / Synth.RATE;
            modulatorIncrement = freq * ratio / Synth.RATE;
            this.index = index / (2 * Math.PI);
            indexFactor = Synth.decayFactor(ring * 0.35);
            levelFactor = Synth.decayFactor(ring);
            length = Synth.frames(seconds);
        }

        @Override
        double next() {
            double envelope = level * Math.min(1, (double) t / ATTACK) * Math.min(1, (double) (length - t) / FADE);
            double sample = Synth.sin(carrierPhase + index * Synth.sin(modulatorPhase)) * envelope;
            carrierPhase += carrierIncrement;
            modulatorPhase += modulatorIncrement;
            if (carrierPhase >= 1) {
                carrierPhase -= 1;
            }
            if (modulatorPhase >= 1) {
                modulatorPhase -= 1;
            }
            index *= indexFactor;
            level *= levelFactor;
            t++;
            return sample;
        }

        @Override
        boolean finished() {
            return t >= length;
        }
    }

    /**
     * A plucked string (the Karplus–Strong method): a burst of noise circulating in a short delay
     * line that softens a little on every pass, the way a real string loses its brightness.
     */
    static final class Pluck extends Voice {

        private static final int FADE = Synth.frames(0.04);

        private final float[] line;
        private final double damping;
        private final int length;
        private int index;
        private int t;

        /**
         * @param brightness 0 for a muted thump to 1 for a bright twang
         * @param sustain    0.99 for short notes to 0.999 for long ones
         */
        Pluck(double freq, double delay, double gain, double pan, double brightness, double sustain,
              double seconds, long seed) {
            super(delay, gain, pan);
            int size = Math.max(2, (int) Math.round(Synth.RATE / freq));
            line = new float[size];
            SplittableRandom random = new SplittableRandom(seed);
            double smoothing = 0.2 + 0.8 * Math.clamp(brightness, 0, 1);
            double previous = 0;
            double mean = 0;
            for (int i = 0; i < size; i++) {
                previous += smoothing * ((random.nextDouble() * 2 - 1) - previous);
                line[i] = (float) previous;
                mean += previous;
            }
            mean /= size;
            double peak = 1e-9;
            for (int i = 0; i < size; i++) {
                line[i] -= (float) mean;
                peak = Math.max(peak, Math.abs(line[i]));
            }
            for (int i = 0; i < size; i++) {
                line[i] /= (float) peak;
            }
            damping = Math.clamp(sustain, 0.9, 0.9999);
            length = Synth.frames(seconds);
        }

        @Override
        double next() {
            int following = index + 1 == line.length ? 0 : index + 1;
            double out = line[index];
            line[index] = (float) (damping * 0.5 * (line[index] + line[following]));
            index = following;
            double fade = Math.min(1, (double) (length - t) / FADE);
            t++;
            return out * fade;
        }

        @Override
        boolean finished() {
            return t >= length;
        }
    }

    /**
     * Filtered noise under a sharp envelope: the clack of chips, the swish of a card, the rustle
     * of paper and the hiss of a shaker. The filter can sweep while it sounds.
     */
    static final class Noise extends Voice {

        private static final int FADE = Synth.frames(0.005);

        private final double lowFrom;
        private final double lowTo;
        private final double high;
        private final int attack;
        private final double decayFactor;
        private final int length;
        private long state;
        private double lowState;
        private double highState;
        private double level = 1;
        private int t;

        /**
         * @param lowFrom  low-pass cut-off at the start, in Hz
         * @param lowTo    low-pass cut-off at the end
         * @param highPass cut-off below which the noise is removed, or 0 for none
         * @param attack   seconds to full level
         * @param decay    seconds to fall to 1/e after the attack
         */
        Noise(double delay, double gain, double pan, double lowFrom, double lowTo, double highPass,
              double attack, double decay, double seconds, long seed) {
            super(delay, gain, pan);
            this.lowFrom = Synth.lowPass(lowFrom);
            this.lowTo = Synth.lowPass(lowTo);
            this.high = highPass > 0 ? Synth.lowPass(highPass) : 0;
            this.attack = Math.max(1, Synth.frames(attack));
            this.decayFactor = Synth.decayFactor(decay);
            this.length = Math.max(1, Synth.frames(seconds));
            this.state = seed == 0 ? 0x9E3779B97F4A7C15L : seed;
        }

        @Override
        double next() {
            state ^= state << 13;
            state ^= state >>> 7;
            state ^= state << 17;
            double white = (state >>> 11) * 0x1.0p-53 * 2 - 1;
            double progress = (double) t / length;
            double a = lowFrom + (lowTo - lowFrom) * progress;
            lowState += a * (white - lowState);
            double out = lowState;
            if (high > 0) {
                highState += high * (lowState - highState);
                out = lowState - highState;
            }
            double envelope;
            if (t < attack) {
                envelope = (double) t / attack;
            } else {
                envelope = level;
                level *= decayFactor;
            }
            envelope *= Math.min(1, (double) (length - t) / FADE);
            t++;
            return out * envelope;
        }

        @Override
        boolean finished() {
            return t >= length;
        }
    }
}
