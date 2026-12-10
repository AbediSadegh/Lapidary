package dev.lapidary.profile;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.profile.Settings.Animations;
import dev.lapidary.profile.Settings.ComputerPace;
import dev.lapidary.profile.Settings.TableColor;
import dev.lapidary.profile.Statistics.Tally;
import dev.lapidary.session.GameMode;
import dev.lapidary.session.GameMode.Family;
import dev.lapidary.session.SavedGame;
import dev.lapidary.session.Seat;
import dev.lapidary.update.Release;
import dev.lapidary.update.Version;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.prefs.AbstractPreferences;
import java.util.prefs.Preferences;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileTest {

    /** Preferences kept in memory, so tests never touch the real store. */
    private static final class MemoryPreferences extends AbstractPreferences {
        private final Map<String, String> values = new HashMap<>();
        private final Map<String, MemoryPreferences> children = new HashMap<>();

        MemoryPreferences(MemoryPreferences parent, String name) {
            super(parent, name);
        }

        @Override
        protected void putSpi(String key, String value) {
            values.put(key, value);
        }

        @Override
        protected String getSpi(String key) {
            return values.get(key);
        }

        @Override
        protected void removeSpi(String key) {
            values.remove(key);
        }

        @Override
        protected void removeNodeSpi() {
            values.clear();
        }

        @Override
        protected String[] keysSpi() {
            return values.keySet().toArray(String[]::new);
        }

        @Override
        protected String[] childrenNamesSpi() {
            return children.keySet().toArray(String[]::new);
        }

        @Override
        protected AbstractPreferences childSpi(String name) {
            return children.computeIfAbsent(name, n -> new MemoryPreferences(this, n));
        }

        @Override
        protected void syncSpi() {
        }

        @Override
        protected void flushSpi() {
        }
    }

    private static Preferences memory() {
        return new MemoryPreferences(null, "");
    }

    // ------------------------------------------------------------------ settings

    @Test
    void settingsStartFromTheDefaultsAndSurviveARestart() {
        Preferences node = memory();
        assertEquals(Settings.DEFAULTS, new SettingsStore(node).load());
        Settings changed = Settings.DEFAULTS.withMasterVolume(0.3).withMusicVolume(0).withEffectsVolume(1)
                .withMuted(true).withFullScreen(true).withAnimations(Animations.OFF)
                .withTableColor(TableColor.ONYX).withComputerPace(ComputerPace.INSTANT)
                .withHighlightAffordable(false).withCheckForUpdates(false);
        new SettingsStore(node).save(changed);
        assertEquals(changed, new SettingsStore(node).load());
    }

    @Test
    void unknownOrOutOfRangeSettingsFallBack() {
        Preferences node = memory();
        node.put("animations", "SPARKLY");
        node.put("tableColor", "PLAID");
        node.putDouble("masterVolume", 7);
        node.put("musicVolume", "loud");
        Settings loaded = new SettingsStore(node).load();
        assertEquals(Animations.FULL, loaded.animations());
        assertEquals(TableColor.EMERALD, loaded.tableColor());
        assertEquals(1, loaded.masterVolume());
        assertEquals(Settings.DEFAULTS.musicVolume(), loaded.musicVolume());
        assertEquals(0, Settings.DEFAULTS.withEffectsVolume(Double.NaN).effectsVolume());
        assertEquals(0, Settings.DEFAULTS.withEffectsVolume(-1).effectsVolume());
    }

    @Test
    void settingsOptionsDescribeThemselves() {
        assertEquals("felt-sapphire", TableColor.SAPPHIRE.styleClass());
        assertTrue(ComputerPace.RELAXED.delay().compareTo(ComputerPace.INSTANT.delay()) > 0);
        assertEquals(0, Animations.OFF.durationScale());
        assertTrue(Stream.of(Animations.values()).allMatch(a -> !a.label().isBlank()));
    }

    // ------------------------------------------------------------------ statistics

    @Test
    void talliesTrackWinsStreaksAndRecords() {
        Tally t = Tally.NONE.after(true, 15, 20).after(true, 18, 17).after(false, 9, 25).after(true, 16, 19);
        assertEquals(4, t.played());
        assertEquals(3, t.won());
        assertEquals(18, t.bestScore());
        assertEquals(17, t.fastestWin(), "only wins count towards the fastest");
        assertEquals(1, t.streak());
        assertEquals(2, t.bestStreak());
        assertEquals(75, t.winPercent());
        assertEquals(0, Tally.NONE.winPercent());
        assertEquals(0, Tally.NONE.after(false, 3, 4).fastestWin());
    }

    @Test
    void statisticsAreKeptPerGameAndCanBeReset() {
        Preferences node = memory();
        StatisticsStore store = new StatisticsStore(node);
        store.record(Family.CLASSIC, true, 16, 21);
        Statistics stats = store.record(Family.DUEL, false, 12, 30);
        assertEquals(new Tally(1, 1, 16, 21, 1, 1), stats.classic());
        assertEquals(new Tally(1, 0, 12, 0, 0, 0), stats.duel());
        assertEquals(stats, new StatisticsStore(node).load(), "kept between runs");
        store.reset();
        assertEquals(Statistics.NONE, store.load());
    }

    // ------------------------------------------------------------------ files

    @Test
    void dataFolderFollowsEachPlatform() {
        Path root = Path.of("").toAbsolutePath();
        Path home = root.resolve("home");
        Path xdg = root.resolve("xdg");
        Map<String, String> none = Map.of();
        assertEquals(Path.of("C:/Users/ada/AppData/Roaming/Lapidary"),
                AppDirs.dataDirectory("Windows 11", home, Map.of("APPDATA", "C:/Users/ada/AppData/Roaming")::get));
        assertEquals(home.resolve("AppData").resolve("Roaming").resolve("Lapidary"),
                AppDirs.dataDirectory("Windows 10", home, none::get));
        assertEquals(home.resolve("Library").resolve("Application Support").resolve("Lapidary"),
                AppDirs.dataDirectory("Mac OS X", home, none::get));
        assertEquals(xdg.resolve("lapidary"),
                AppDirs.dataDirectory("Linux", home, Map.of("XDG_DATA_HOME", xdg.toString())::get));
        assertEquals(home.resolve(".local").resolve("share").resolve("lapidary"),
                AppDirs.dataDirectory("Linux", home, Map.of("XDG_DATA_HOME", "relative/ignored")::get));
        assertEquals(home.resolve(".local").resolve("share").resolve("lapidary"),
                AppDirs.dataDirectory("FreeBSD", home, none::get));
    }

    @Test
    void theSaveSlotStoresReplacesAndClears(@TempDir Path folder) throws IOException {
        SaveSlot slot = new SaveSlot(folder.resolve("nested").resolve("save.properties"));
        assertFalse(slot.exists());
        assertTrue(slot.load().isEmpty());

        SavedGame first = game("Round 1");
        slot.store(first);
        assertEquals(first, slot.load().orElseThrow());
        SavedGame second = game("Round 2");
        slot.store(second);
        assertEquals(second, slot.load().orElseThrow());
        try (Stream<Path> files = Files.list(slot.file().getParent())) {
            assertEquals(List.of(slot.file()), files.toList(), "no temporary files are left behind");
        }

        slot.clear();
        assertFalse(slot.exists());
        slot.clear();
    }

    @Test
    void anUnreadableSaveIsIgnored(@TempDir Path folder) throws IOException {
        SaveSlot slot = new SaveSlot(folder.resolve("save.properties"));
        Files.writeString(slot.file(), "this is not a saved game");
        assertTrue(slot.load().isEmpty());
    }

    private static SavedGame game(String progress) {
        return new SavedGame(GameMode.CLASSIC, List.of(Seat.human("Ada"), Seat.ai("Beryl", Difficulty.HARD)), 5,
                List.of(), Instant.parse("2026-12-10T09:00:00Z"), progress);
    }

    // ------------------------------------------------------------------ new versions

    private static Version version(String text) {
        return Version.parse(text).orElseThrow();
    }

    private static Release release(String version) {
        return new Release(version(version),
                URI.create("https://github.com/AbediSadegh/Lapidary/releases/tag/v" + version));
    }

    @Test
    void theGameAsksAboutNewVersionsAtMostOnceADay() {
        Preferences node = memory();
        Instant start = Instant.parse("2026-12-01T09:00:00Z");
        UpdateCheck fresh = new UpdateCheck(node, version("1.2.0"), Clock.fixed(start, ZoneOffset.UTC));
        assertTrue(fresh.due(), "never asked before");
        fresh.record(Optional.empty());
        assertFalse(fresh.due());

        UpdateCheck evening = new UpdateCheck(node, version("1.2.0"),
                Clock.fixed(start.plus(Duration.ofHours(23)), ZoneOffset.UTC));
        assertFalse(evening.due(), "asked less than a day ago");
        UpdateCheck nextDay = new UpdateCheck(node, version("1.2.0"),
                Clock.fixed(start.plus(UpdateCheck.INTERVAL), ZoneOffset.UTC));
        assertTrue(nextDay.due());
        UpdateCheck turnedBack = new UpdateCheck(node, version("1.2.0"),
                Clock.fixed(start.minus(Duration.ofDays(3)), ZoneOffset.UTC));
        assertTrue(turnedBack.due(), "a clock turned back does not silence the check for days");
    }

    @Test
    void onlyNewerReleasesAreShownUntilSetAside() {
        Preferences node = memory();
        Clock clock = Clock.fixed(Instant.parse("2026-12-01T09:00:00Z"), ZoneOffset.UTC);
        UpdateCheck check = new UpdateCheck(node, version("1.2.0"), clock);
        assertEquals(Optional.empty(), check.notice(), "nothing heard yet");

        check.record(Optional.of(release("1.2.0")));
        assertEquals(Optional.empty(), check.notice(), "this copy is the latest");

        check.record(Optional.of(release("1.3.0")));
        assertEquals(Optional.of(release("1.3.0")), check.notice());
        assertEquals(Optional.of(release("1.3.0")), new UpdateCheck(node, version("1.2.0"), clock).notice(),
                "the answer is remembered between runs");
        assertEquals(Optional.empty(), new UpdateCheck(node, version("1.3.0"), clock).notice(),
                "the player has updated");

        check.setAside(release("1.3.0"));
        assertEquals(Optional.empty(), check.notice(), "set aside");
        check.record(Optional.of(release("1.3.1")));
        assertEquals(Optional.of(release("1.3.1")), check.notice(), "a newer release is shown again");

        check.record(Optional.empty());
        assertEquals(Optional.empty(), check.notice(), "the release was withdrawn");
    }

    @Test
    void onlySecurePagesAreOffered() {
        Preferences node = memory();
        UpdateCheck check = new UpdateCheck(node, version("1.2.0"), Clock.systemUTC());
        check.record(Optional.of(new Release(version("9.0"), URI.create("http://example.com/lapidary"))));
        assertEquals(Optional.empty(), check.notice());
        node.put("latestPage", "not a page at all");
        assertEquals(Optional.empty(), check.notice());
    }

    // ------------------------------------------------------------------ the Claude assistant

    @Test
    void theAssistantsSetupSurvivesARestartAndNeverShowsTheKey() {
        Preferences node = memory();
        assertEquals(AssistantConfig.DEFAULTS, new AssistantStore(node).load());
        assertEquals(dev.lapidary.assistant.ClaudeModel.OPUS, AssistantConfig.DEFAULTS.model());
        assertTrue(AssistantConfig.DEFAULTS.key().isEmpty());

        AssistantConfig mine = AssistantConfig.DEFAULTS.withApiKey("  sk-ant-secret  ")
                .withModel(dev.lapidary.assistant.ClaudeModel.HAIKU).withTips(true);
        new AssistantStore(node).save(mine);
        AssistantConfig loaded = new AssistantStore(node).load();
        assertEquals(mine, loaded);
        assertEquals(Optional.of("sk-ant-secret"), loaded.key(), "trimmed");
        assertFalse(loaded.toString().contains("secret"), loaded.toString());

        new AssistantStore(node).save(loaded.withApiKey(""));
        assertTrue(new AssistantStore(node).load().key().isEmpty(), "a cleared key is gone");
        node.put("model", "gpt-4");
        assertEquals(AssistantConfig.DEFAULTS.model(), new AssistantStore(node).load().model(),
                "an unknown model falls back to the default");
    }
}
