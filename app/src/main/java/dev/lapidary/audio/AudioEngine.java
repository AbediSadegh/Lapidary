package dev.lapidary.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import java.util.List;
import java.util.Queue;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Plays the game's music and sound effects through the computer's default sound output, using the
 * Java sound API available on every platform. A dedicated thread mixes and writes the sound; the
 * methods here only leave it instructions, so they are safe and cheap to call from any thread,
 * including the user interface. Without a usable sound device the engine stays silent and every
 * method still works.
 */
public final class AudioEngine implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(AudioEngine.class.getName());
    private static final int BLOCK_FRAMES = 512;
    /** About 70 ms: short enough that sounds follow clicks closely, long enough not to stutter. */
    private static final int BUFFER_FRAMES = BLOCK_FRAMES * 6;
    private static final AudioFormat FORMAT = new AudioFormat(Synth.RATE, 16, 2, true, false);

    private final Queue<Consumer<MixBus>> commands = new ConcurrentLinkedQueue<>();
    private final MixBus bus = new MixBus();
    /** Varies the sound effects; used on the audio thread only. */
    private final SplittableRandom voiceRandom = new SplittableRandom();
    private final SplittableRandom musicSeeds = new SplittableRandom();
    private final Thread thread;
    private volatile boolean running = true;
    private volatile boolean failed;
    private MusicTheme requestedTheme;

    private AudioEngine(boolean enabled) {
        if (enabled) {
            thread = Thread.ofPlatform().name("lapidary-audio").daemon(true).priority(Thread.MAX_PRIORITY)
                    .start(this::run);
        } else {
            thread = null;
            failed = true;
        }
    }

    /** Starts playing through the default sound output; opening it happens in the background. */
    public static AudioEngine start() {
        return new AudioEngine(true);
    }

    /** An engine that never makes a sound, for tests and for machines without sound. */
    public static AudioEngine silent() {
        return new AudioEngine(false);
    }

    /** False once it is known that no sound can be played. */
    public boolean isAvailable() {
        return !failed;
    }

    public void play(SoundEffect effect) {
        play(effect, 0);
    }

    /** Plays a sound effect after {@code delaySeconds}, for example to match an animation. */
    public void play(SoundEffect effect, double delaySeconds) {
        submit(bus -> {
            List<Voice> voices = effect.voices(voiceRandom);
            int wait = Synth.frames(Math.max(0, delaySeconds));
            if (wait > 0) {
                voices.forEach(v -> v.later(wait));
            }
            bus.play(voices);
        });
    }

    /** Crossfades to music of the given mood; nothing changes if that mood is already playing. */
    public synchronized void playMusic(MusicTheme theme) {
        if (theme == requestedTheme) {
            return;
        }
        requestedTheme = theme;
        long seed = musicSeeds.nextLong();
        submit(bus -> bus.setMusic(theme == null ? null : new MusicGenerator(theme, seed)));
    }

    /** Fades the music out. */
    public void stopMusic() {
        playMusic(null);
    }

    /**
     * Sets the volumes, each from 0 to 1 as a person would set a slider; {@code muted} silences
     * everything without forgetting the volumes.
     */
    public void setVolumes(double master, double music, double effects, boolean muted) {
        double m = muted ? 0 : perceived(master);
        double mu = perceived(music);
        double e = perceived(effects);
        submit(bus -> bus.setLevels(m, mu, e));
    }

    /** Maps a slider position to an amplitude, so equal slider steps sound like equal changes. */
    static double perceived(double slider) {
        double x = Math.clamp(slider, 0, 1);
        return x * x;
    }

    @Override
    public void close() {
        running = false;
        commands.clear();
        if (thread != null) {
            try {
                thread.join(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void submit(Consumer<MixBus> command) {
        if (!failed && running) {
            commands.add(command);
        }
    }

    private void run() {
        SourceDataLine line;
        try {
            line = openLine();
        } catch (LineUnavailableException | SecurityException e) {
            LOG.log(Level.INFO, "No sound output is available; the game stays silent. " + e.getMessage());
            failed = true;
            commands.clear();
            return;
        }
        try (line) {
            line.start();
            float[] mix = new float[BLOCK_FRAMES * 2];
            byte[] bytes = new byte[BLOCK_FRAMES * 4];
            while (running) {
                for (Consumer<MixBus> command; (command = commands.poll()) != null; ) {
                    command.accept(bus);
                }
                bus.render(mix, BLOCK_FRAMES);
                for (int i = 0; i < mix.length; i++) {
                    int sample = Math.round(mix[i] * 32_767);
                    bytes[2 * i] = (byte) sample;
                    bytes[2 * i + 1] = (byte) (sample >> 8);
                }
                line.write(bytes, 0, bytes.length);
            }
            line.stop();
            line.flush();
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Sound stopped after an error", e);
            failed = true;
            commands.clear();
        }
    }

    /** The default output, or else the first device that accepts the game's sound format. */
    private static SourceDataLine openLine() throws LineUnavailableException {
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, FORMAT);
        String problem;
        try {
            return open((SourceDataLine) AudioSystem.getLine(info));
        } catch (LineUnavailableException | IllegalArgumentException e) {
            problem = e.getMessage();
        }
        for (Mixer.Info mixerInfo : AudioSystem.getMixerInfo()) {
            Mixer mixer = AudioSystem.getMixer(mixerInfo);
            if (!mixer.isLineSupported(info)) {
                continue;
            }
            try {
                return open((SourceDataLine) mixer.getLine(info));
            } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
                LOG.log(Level.FINE, "Sound device " + mixerInfo.getName() + " refused", e);
            }
        }
        throw new LineUnavailableException(problem);
    }

    private static SourceDataLine open(SourceDataLine line) throws LineUnavailableException {
        line.open(FORMAT, BUFFER_FRAMES * FORMAT.getFrameSize());
        return line;
    }
}
