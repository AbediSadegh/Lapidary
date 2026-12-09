package dev.lapidary.profile;

import dev.lapidary.session.AutoSaver;
import dev.lapidary.session.SavedGame;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The file holding the unfinished game. A save is written beside the file and then moved over it,
 * so a crash or power cut mid-write leaves the previous save intact rather than a broken one.
 */
public final class SaveSlot implements AutoSaver.Target {

    private static final Logger LOG = Logger.getLogger(SaveSlot.class.getName());

    private final Path file;

    public SaveSlot(Path file) {
        this.file = Objects.requireNonNull(file);
    }

    /** The slot in the game's data folder. */
    public static SaveSlot standard() {
        return new SaveSlot(AppDirs.dataDirectory().resolve("unfinished-game.properties"));
    }

    public Path file() {
        return file;
    }

    public boolean exists() {
        return Files.isRegularFile(file);
    }

    /** The saved game, or empty when there is none or it cannot be read. */
    public Optional<SavedGame> load() {
        if (!exists()) {
            return Optional.empty();
        }
        try {
            return Optional.of(SavedGame.decode(Files.readString(file, StandardCharsets.UTF_8)));
        } catch (IOException | IllegalArgumentException e) {
            LOG.log(Level.WARNING, "Ignoring an unreadable saved game at " + file, e);
            return Optional.empty();
        }
    }

    @Override
    public void store(SavedGame game) throws IOException {
        Path folder = file.toAbsolutePath().getParent();
        Files.createDirectories(folder);
        Path temporary = Files.createTempFile(folder, "save-", ".tmp");
        try {
            Files.writeString(temporary, game.encode(), StandardCharsets.UTF_8);
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    @Override
    public void clear() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Could not remove the saved game at " + file, e);
        }
    }
}
