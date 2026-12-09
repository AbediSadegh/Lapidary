package dev.lapidary.audio;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

/**
 * Mixes the music and the sound effects into the final stereo signal: it applies the volume
 * levels, glides between them so changes never click, crossfades from one piece of music to the
 * next and keeps the result within full scale. Used by the audio thread only; it does no I/O, so
 * it can be tested by rendering.
 */
final class MixBus {

    /** Sound effect voices that may sound at once; the oldest give way beyond this. */
    static final int MAX_EFFECT_VOICES = 64;
    /** Seconds a piece of music takes to fade in, or out when another replaces it. */
    static final double CROSSFADE = 2.0;

    private static final double GLIDE = 1 - Math.exp(-1 / (0.04 * Synth.RATE));
    private static final double FADE_STEP = 1 / (CROSSFADE * Synth.RATE);

    private final List<Voice> effects = new ArrayList<>();
    private float[] musicLeft = new float[0];
    private float[] musicRight = new float[0];
    private float[] oldLeft = new float[0];
    private float[] oldRight = new float[0];
    private float[] effectLeft = new float[0];
    private float[] effectRight = new float[0];

    private MusicGenerator music;
    private MusicGenerator outgoing;
    private double musicFade;
    private double outgoingFade;

    private double master;
    private double musicLevel;
    private double effectsLevel;
    private double targetMaster;
    private double targetMusic;
    private double targetEffects;

    /** Sets the levels as amplitudes from 0 to 1; the mix glides to them. */
    void setLevels(double master, double music, double effects) {
        targetMaster = Math.clamp(master, 0, 1);
        targetMusic = Math.clamp(music, 0, 1);
        targetEffects = Math.clamp(effects, 0, 1);
    }

    /** Jumps to the levels without gliding; for starting up. */
    void setLevelsNow(double master, double music, double effects) {
        setLevels(master, music, effects);
        this.master = targetMaster;
        this.musicLevel = targetMusic;
        this.effectsLevel = targetEffects;
    }

    void play(List<Voice> voices) {
        effects.addAll(voices);
        while (effects.size() > MAX_EFFECT_VOICES) {
            effects.removeFirst();
        }
    }

    /** Fades the current music out and {@code next} in; null just fades out. */
    void setMusic(MusicGenerator next) {
        if (music != null) {
            outgoing = music;
            outgoingFade = musicFade;
        }
        music = next;
        musicFade = 0;
    }

    MusicTheme musicTheme() {
        return music == null ? null : music.theme();
    }

    int effectVoices() {
        return effects.size();
    }

    /** True while replaced music is still fading out. */
    boolean fadingOut() {
        return outgoing != null;
    }

    /** Renders the next frames as interleaved stereo samples (left, right, left…) within ±1. */
    void render(float[] out, int frames) {
        ensureCapacity(frames);
        Arrays.fill(musicLeft, 0, frames, 0);
        Arrays.fill(musicRight, 0, frames, 0);
        Arrays.fill(oldLeft, 0, frames, 0);
        Arrays.fill(oldRight, 0, frames, 0);
        Arrays.fill(effectLeft, 0, frames, 0);
        Arrays.fill(effectRight, 0, frames, 0);

        // Music that cannot be heard is paused rather than computed; it resumes where it was.
        boolean musicAudible = targetMusic > 0 || musicLevel > 1e-4;
        if (musicAudible && music != null) {
            music.render(musicLeft, musicRight, frames);
        }
        if (musicAudible && outgoing != null) {
            outgoing.render(oldLeft, oldRight, frames);
        }
        for (Iterator<Voice> it = effects.iterator(); it.hasNext(); ) {
            if (!it.next().mix(effectLeft, effectRight, 0, frames)) {
                it.remove();
            }
        }

        for (int i = 0; i < frames; i++) {
            master += (targetMaster - master) * GLIDE;
            musicLevel += (targetMusic - musicLevel) * GLIDE;
            effectsLevel += (targetEffects - effectsLevel) * GLIDE;
            if (musicAudible) {
                if (music != null && musicFade < 1) {
                    musicFade = Math.min(1, musicFade + FADE_STEP);
                }
                if (outgoing != null) {
                    outgoingFade = Math.max(0, outgoingFade - FADE_STEP);
                }
            }
            double m = musicLevel * fadeCurve(musicFade);
            double o = musicLevel * fadeCurve(outgoingFade);
            double left = (musicLeft[i] * m + oldLeft[i] * o + effectLeft[i] * effectsLevel) * master;
            double right = (musicRight[i] * m + oldRight[i] * o + effectRight[i] * effectsLevel) * master;
            out[2 * i] = (float) Synth.limit(left);
            out[2 * i + 1] = (float) Synth.limit(right);
        }
        if (outgoing != null && outgoingFade <= 0) {
            outgoing = null;
        }
    }

    /** An equal-power shape for fades, so a crossfade does not dip in the middle. */
    private static double fadeCurve(double x) {
        return Math.sin(Math.clamp(x, 0, 1) * Math.PI / 2);
    }

    private void ensureCapacity(int frames) {
        if (musicLeft.length < frames) {
            musicLeft = new float[frames];
            musicRight = new float[frames];
            oldLeft = new float[frames];
            oldRight = new float[frames];
            effectLeft = new float[frames];
            effectRight = new float[frames];
        }
    }
}
