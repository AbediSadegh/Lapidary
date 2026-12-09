package dev.lapidary.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudioTest {

    private static final int BLOCK = 512;

    /** Renders {@code seconds} of the bus as interleaved stereo. */
    private static float[] render(MixBus bus, double seconds) {
        int frames = Synth.frames(seconds) / BLOCK * BLOCK;
        float[] out = new float[frames * 2];
        float[] block = new float[BLOCK * 2];
        for (int f = 0; f < frames; f += BLOCK) {
            bus.render(block, BLOCK);
            System.arraycopy(block, 0, out, f * 2, block.length);
        }
        return out;
    }

    private static float[] renderMusic(MusicTheme theme, long seed, double seconds) {
        MusicGenerator music = new MusicGenerator(theme, seed);
        int frames = Synth.frames(seconds) / BLOCK * BLOCK;
        float[] out = new float[frames];
        float[] l = new float[BLOCK];
        float[] r = new float[BLOCK];
        for (int f = 0; f < frames; f += BLOCK) {
            Arrays.fill(l, 0);
            Arrays.fill(r, 0);
            music.render(l, r, BLOCK);
            System.arraycopy(l, 0, out, f, BLOCK);
        }
        return out;
    }

    private static double peak(float[] samples) {
        double peak = 0;
        for (float s : samples) {
            assertTrue(Float.isFinite(s), "every sample is a number");
            peak = Math.max(peak, Math.abs(s));
        }
        return peak;
    }

    private static double rms(float[] samples) {
        double sum = 0;
        for (float s : samples) {
            sum += s * s;
        }
        return Math.sqrt(sum / samples.length);
    }

    // ------------------------------------------------------------------ sound effects

    @ParameterizedTest
    @EnumSource(SoundEffect.class)
    void everyEffectIsAudibleWithoutClippingAndEnds(SoundEffect effect) {
        SplittableRandom random = new SplittableRandom(3);
        for (int playing = 0; playing < 5; playing++) {
            List<Voice> voices = effect.voices(random);
            assertFalse(voices.isEmpty());
            int frames = Synth.frames(4);
            float[] l = new float[frames];
            float[] r = new float[frames];
            for (Voice v : voices) {
                assertFalse(v.mix(l, r, 0, frames), effect + " should end within four seconds");
            }
            double peak = Math.max(peak(l), peak(r));
            assertTrue(peak > 0.05, effect + " should be audible, peak " + peak);
            assertTrue(peak < 1.0, effect + " should not clip, peak " + peak);
        }
    }

    @Test
    void repeatedEffectsVary() {
        SplittableRandom random = new SplittableRandom(9);
        float[] first = soloLeft(SoundEffect.TOKENS.voices(random));
        float[] second = soloLeft(SoundEffect.TOKENS.voices(random));
        assertFalse(Arrays.equals(first, second));
    }

    private static float[] soloLeft(List<Voice> voices) {
        int frames = Synth.frames(1);
        float[] l = new float[frames];
        float[] r = new float[frames];
        voices.forEach(v -> v.mix(l, r, 0, frames));
        return l;
    }

    // ------------------------------------------------------------------ music

    @ParameterizedTest
    @EnumSource(MusicTheme.class)
    void musicIsAudibleBoundedAndDoesNotPileUpVoices(MusicTheme theme) {
        MusicGenerator music = new MusicGenerator(theme, 11);
        float[] l = new float[BLOCK];
        float[] r = new float[BLOCK];
        List<Float> blockLevels = new ArrayList<>();
        int mostVoices = 0;
        for (int f = 0; f < Synth.RATE * 90; f += BLOCK) {
            Arrays.fill(l, 0);
            Arrays.fill(r, 0);
            music.render(l, r, BLOCK);
            assertTrue(peak(l) < 1.0 && peak(r) < 1.0, "music stays below full scale");
            blockLevels.add((float) rms(l));
            mostVoices = Math.max(mostVoices, music.activeVoices());
        }
        double overall = Math.sqrt(blockLevels.stream().mapToDouble(x -> x * x).average().orElseThrow());
        assertTrue(overall > 0.03, theme + " should be audible, rms " + overall);
        assertTrue(mostVoices < 40, theme + " finished notes must be released, peak voices " + mostVoices);
    }

    @Test
    void theSameSeedComposesTheSameMusic() {
        assertArrayEquals(renderMusic(MusicTheme.TABLE, 5, 10), renderMusic(MusicTheme.TABLE, 5, 10));
        assertFalse(Arrays.equals(renderMusic(MusicTheme.TABLE, 5, 10), renderMusic(MusicTheme.TABLE, 6, 10)));
    }

    @Test
    void musicKeepsChanging() {
        float[] music = renderMusic(MusicTheme.DUEL, 21, 60);
        int window = Synth.frames(8);
        float[] early = Arrays.copyOfRange(music, 0, window);
        float[] later = Arrays.copyOfRange(music, window * 4, window * 5);
        assertFalse(Arrays.equals(early, later));
    }

    @Test
    void themesHaveDifferentKeys() {
        assertEquals(62, MusicTheme.MENU.note(0));
        assertEquals(62 + 12, MusicTheme.MENU.note(7));
        assertEquals(57 + 3, MusicTheme.TABLE.note(2), "dorian has a minor third");
        assertEquals(52 - 2, MusicTheme.DUEL.note(-1), "degrees below the tonic continue downwards");
    }

    // ------------------------------------------------------------------ mixing

    @Test
    void mutedMeansSilent() {
        MixBus bus = new MixBus();
        bus.setLevelsNow(0, 1, 1);
        bus.setMusic(new MusicGenerator(MusicTheme.MENU, 1));
        bus.play(SoundEffect.VICTORY.voices(new SplittableRandom(1)));
        assertEquals(0, peak(render(bus, 2)));
    }

    @Test
    void effectsPlayAndAreReleased() {
        MixBus bus = new MixBus();
        bus.setLevelsNow(1, 0, 1);
        bus.play(SoundEffect.BUY.voices(new SplittableRandom(1)));
        assertTrue(bus.effectVoices() > 0);
        assertTrue(peak(render(bus, 0.5)) > 0.05);
        render(bus, 3);
        assertEquals(0, bus.effectVoices());
    }

    @Test
    void manyLoudSoundsAtOnceStayWithinFullScale() {
        MixBus bus = new MixBus();
        bus.setLevelsNow(1, 1, 1);
        bus.setMusic(new MusicGenerator(MusicTheme.DUEL, 2));
        SplittableRandom random = new SplittableRandom(4);
        for (int i = 0; i < 30; i++) {
            bus.play(SoundEffect.STRONGHOLD.voices(random));
        }
        assertTrue(bus.effectVoices() <= MixBus.MAX_EFFECT_VOICES);
        float[] out = render(bus, 1);
        assertTrue(peak(out) <= 1.0);
        assertTrue(peak(out) > 0.6, "the pile-up is loud, but limited");
    }

    @Test
    void volumeChangesGlideToTheirTarget() {
        MixBus bus = new MixBus();
        bus.setLevelsNow(1, 1, 1);
        bus.setMusic(new MusicGenerator(MusicTheme.TABLE, 3));
        render(bus, 3);
        bus.setLevels(0, 1, 1);
        float[] out = render(bus, 1);
        float[] start = Arrays.copyOfRange(out, 0, 400);
        float[] end = Arrays.copyOfRange(out, out.length - 4000, out.length);
        assertTrue(peak(start) > 0, "no sudden cut when the volume changes");
        assertTrue(peak(end) < 1e-3, "the change completes within a second");
    }

    @Test
    void newMusicCrossfadesFromTheOld() {
        MixBus bus = new MixBus();
        bus.setLevelsNow(1, 1, 1);
        bus.setMusic(new MusicGenerator(MusicTheme.MENU, 1));
        render(bus, 3);
        bus.setMusic(new MusicGenerator(MusicTheme.DUEL, 1));
        assertEquals(MusicTheme.DUEL, bus.musicTheme());
        assertTrue(bus.fadingOut());
        render(bus, MixBus.CROSSFADE + 0.1);
        assertFalse(bus.fadingOut(), "the old music is dropped once faded");
        bus.setMusic(null);
        render(bus, MixBus.CROSSFADE + 0.1);
        assertEquals(null, bus.musicTheme());
        assertTrue(peak(render(bus, 4)) < 0.02, "only the echo tail may remain");
    }

    @Test
    void sliderPositionsMapToPerceivedLoudness() {
        assertEquals(0, AudioEngine.perceived(0));
        assertEquals(1, AudioEngine.perceived(1));
        assertEquals(0.25, AudioEngine.perceived(0.5), 1e-9);
        assertEquals(1, AudioEngine.perceived(7));
        assertEquals(0, AudioEngine.perceived(-1));
    }

    @Test
    void limiterIsTransparentForQuietSoundsAndCapsLoudOnes() {
        assertEquals(0.3, Synth.limit(0.3), 1e-12);
        assertEquals(-0.5, Synth.limit(-0.5), 1e-12);
        assertTrue(Synth.limit(5) < 1 && Synth.limit(5) > 0.95);
        assertTrue(Synth.limit(-5) > -1);
        assertTrue(Synth.limit(0.7) > Synth.limit(0.65), "still rising past the knee");
    }

    // ------------------------------------------------------------------ engine

    @Test
    void aSilentEngineAcceptsEverything() {
        try (AudioEngine engine = AudioEngine.silent()) {
            assertFalse(engine.isAvailable());
            engine.setVolumes(0.5, 0.5, 0.5, false);
            engine.playMusic(MusicTheme.MENU);
            engine.play(SoundEffect.CLICK);
            engine.play(SoundEffect.BUY, 0.3);
            engine.stopMusic();
        }
    }

    @Test
    @Timeout(10)
    void theRealEngineStartsAndClosesPromptlyWithOrWithoutASoundDevice() {
        AudioEngine engine = AudioEngine.start();
        engine.setVolumes(0, 0, 0, true);
        engine.playMusic(MusicTheme.MENU);
        engine.play(SoundEffect.CLICK);
        engine.close();
    }
}
