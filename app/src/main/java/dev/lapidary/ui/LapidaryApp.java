package dev.lapidary.ui;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.audio.AudioEngine;
import dev.lapidary.audio.MusicTheme;
import dev.lapidary.audio.SoundEffect;
import dev.lapidary.online.OnlineClient;
import dev.lapidary.assistant.AssistantException;
import dev.lapidary.assistant.Claude;
import dev.lapidary.assistant.LanguageModel;
import dev.lapidary.profile.AssistantConfig;
import dev.lapidary.profile.AssistantStore;
import dev.lapidary.profile.SaveSlot;
import dev.lapidary.profile.Settings;
import dev.lapidary.profile.SettingsStore;
import dev.lapidary.profile.Statistics;
import dev.lapidary.profile.StatisticsStore;
import dev.lapidary.profile.UpdateCheck;
import dev.lapidary.session.AutoSaver;
import dev.lapidary.session.GameMode;
import dev.lapidary.session.GameSession;
import dev.lapidary.session.LocalSession;
import dev.lapidary.session.Ruleset;
import dev.lapidary.session.Rulesets;
import dev.lapidary.session.SavedGame;
import dev.lapidary.session.Seat;
import dev.lapidary.session.SeatKind;
import dev.lapidary.session.SessionListener;
import dev.lapidary.update.Release;
import dev.lapidary.update.ReleaseFeed;
import dev.lapidary.update.Version;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.event.ActionEvent;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ButtonType;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

import java.io.IOException;
import java.lang.module.ModuleDescriptor;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.prefs.Preferences;
import java.util.stream.IntStream;

/** The application: owns the window, the settings and the sound, and switches between screens. */
public final class LapidaryApp extends Application {

    private static final Logger LOG = Logger.getLogger(LapidaryApp.class.getName());

    /** Toggles full screen: F11, or Control-Command-F as is usual on macOS. */
    static final KeyCombination FULL_SCREEN_KEY = isMac()
            ? new KeyCodeCombination(KeyCode.F, KeyCombination.CONTROL_DOWN, KeyCombination.META_DOWN)
            : new KeyCodeCombination(KeyCode.F11);

    private static final String PREF_NAME = "playerName";
    private static final String PREF_HOST = "lastHost";
    private static final String PREF_SERVER = "lastServer";
    private static final String PREF_ONLINE_SEAT = "lastOnlineSeat";
    private static final String PREF_MODE = "lastMode";
    /** The GitHub repository releases are published in; the game tells its player about newer ones. */
    private static final String RELEASES = "AbediSadegh/Lapidary";

    private final Preferences preferences = Preferences.userNodeForPackage(LapidaryApp.class);
    private final SettingsStore settingsStore = SettingsStore.standard();
    private final AssistantStore assistantStore = AssistantStore.standard();
    private final ObjectProperty<AssistantConfig> assistant = new SimpleObjectProperty<>(AssistantConfig.DEFAULTS);
    /** The connection to Claude, made on first use for the setup it was made with. Guarded by this. */
    private Claude claude;
    private AssistantConfig claudeFor;
    private final StatisticsStore statisticsStore = StatisticsStore.standard();
    private final SaveSlot saveSlot = SaveSlot.standard();
    private final ObjectProperty<Settings> settings = new SimpleObjectProperty<>(Settings.DEFAULTS);
    private final ObjectProperty<Release> updateNotice = new SimpleObjectProperty<>();
    /** Null for a copy that does not know its own version, such as one started from an IDE. */
    private UpdateCheck updates;
    private AudioEngine audio = AudioEngine.silent();
    private Stage stage;
    private Scene scene;
    /** The game this computer runs, whose computer players follow the pace setting. */
    private LocalSession<?, ?> runningLocal;
    /** Releases whatever the current screen holds open (a session, server or connection). */
    private Runnable cleanup = () -> { };

    @Override
    public void start(Stage primaryStage) {
        this.stage = primaryStage;
        settings.set(settingsStore.load());
        assistant.set(assistantStore.load());
        updates = ownVersion().map(UpdateCheck::standard).orElse(null);
        audio = AudioEngine.start();
        applyAudio(settings.get());

        scene = new Scene(new StackPane(), 1440, 900);
        scene.getStylesheets().add(Objects.requireNonNull(
                LapidaryApp.class.getResource("lapidary.css"), "lapidary.css missing").toExternalForm());
        // Every button press gets a soft click, wherever it is.
        scene.addEventFilter(ActionEvent.ACTION, e -> {
            if (e.getTarget() instanceof ButtonBase) {
                sound(SoundEffect.CLICK);
            }
        });
        scene.addEventHandler(KeyEvent.KEY_PRESSED, this::shortcut);

        stage.setTitle("Lapidary");
        stage.getIcons().setAll(AppIcon.images());
        stage.setMinWidth(940);
        stage.setMinHeight(620);
        stage.setScene(scene);
        stage.setFullScreenExitKeyCombination(FULL_SCREEN_KEY);
        stage.setFullScreenExitHint("Press " + FULL_SCREEN_KEY.getDisplayText() + " to leave full screen.");
        stage.fullScreenProperty().addListener((obs, was, now) -> {
            if (now != settings.get().fullScreen()) {
                updateSettings(s -> s.withFullScreen(now));
            }
        });
        settings.addListener((obs, old, now) -> {
            applySettings(now);
            if (now.checkForUpdates() != old.checkForUpdates()) {
                refreshUpdateNotice();
                checkForUpdates();
            }
        });
        refreshUpdateNotice();
        showMenu();
        stage.show();
        stage.setFullScreen(settings.get().fullScreen());
        checkForUpdates();
    }

    @Override
    public void stop() {
        closeClaude();
        runCleanup();
        audio.close();
        Platform.exit();
    }

    Stage stage() {
        return stage;
    }

    // ------------------------------------------------------------------ settings, sound, statistics

    Settings settings() {
        return settings.get();
    }

    ReadOnlyObjectProperty<Settings> settingsProperty() {
        return settings;
    }

    /** Changes the settings; they take effect at once and are remembered. */
    void updateSettings(UnaryOperator<Settings> change) {
        settings.set(change.apply(settings.get()));
    }

    AudioEngine audio() {
        return audio;
    }

    void sound(SoundEffect effect) {
        audio.play(effect);
    }

    void sound(SoundEffect effect, double delaySeconds) {
        audio.play(effect, delaySeconds);
    }

    Statistics statistics() {
        return statisticsStore.load();
    }

    void resetStatistics() {
        statisticsStore.reset();
    }

    private void applySettings(Settings now) {
        settingsStore.save(now);
        applyAudio(now);
        if (stage.isFullScreen() != now.fullScreen()) {
            stage.setFullScreen(now.fullScreen());
        }
        if (runningLocal != null) {
            runningLocal.setAiDelay(now.computerPace().delay());
        }
    }

    private void applyAudio(Settings s) {
        audio.setVolumes(s.masterVolume(), s.musicVolume(), s.effectsVolume(), s.muted());
    }

    private void shortcut(KeyEvent e) {
        if (FULL_SCREEN_KEY.match(e)) {
            updateSettings(s -> s.withFullScreen(!s.fullScreen()));
            e.consume();
        } else if (e.getCode() == KeyCode.M && !e.isShortcutDown() && !e.isAltDown()
                && !(scene.getFocusOwner() instanceof TextInputControl)) {
            updateSettings(s -> s.withMuted(!s.muted()));
            e.consume();
        }
    }

    // ------------------------------------------------------------------ preferences

    String playerName() {
        return preferences.get(PREF_NAME, System.getProperty("user.name", "Player"));
    }

    void setPlayerName(String name) {
        if (!name.isBlank()) {
            preferences.put(PREF_NAME, name.strip());
        }
    }

    String lastHost() {
        return preferences.get(PREF_HOST, "");
    }

    void setLastHost(String host) {
        preferences.put(PREF_HOST, host);
    }

    /** The online server connected to last, or empty. */
    String lastServer() {
        return preferences.get(PREF_SERVER, "");
    }

    void setLastServer(String server) {
        preferences.put(PREF_SERVER, server);
    }

    /** A seat in an online game the player can take back: the server's address, the game's code, the token. */
    record OnlineSeat(String server, String code, String token) {
    }

    /** The online game the player last sat down in, which they may take back after a crash or restart. */
    Optional<OnlineSeat> lastOnlineSeat() {
        String[] parts = preferences.get(PREF_ONLINE_SEAT, "").split("\n");
        return parts.length == 3 ? Optional.of(new OnlineSeat(parts[0], parts[1], parts[2])) : Optional.empty();
    }

    void setLastOnlineSeat(OnlineSeat seat) {
        preferences.put(PREF_ONLINE_SEAT, String.join("\n", seat.server(), seat.code(), seat.token()));
    }

    void forgetLastOnlineSeat() {
        preferences.remove(PREF_ONLINE_SEAT);
    }

    /** The game chosen last time, so the setup screens start from it. */
    GameMode lastMode() {
        try {
            return GameMode.decode(preferences.get(PREF_MODE, GameMode.CLASSIC.encode()));
        } catch (IllegalArgumentException e) {
            return GameMode.CLASSIC;
        }
    }

    void setLastMode(GameMode mode) {
        preferences.put(PREF_MODE, mode.encode());
    }

    // ------------------------------------------------------------------ new versions

    /** This copy's version, recorded in its module when it was built. */
    static Optional<Version> ownVersion() {
        ModuleDescriptor descriptor = LapidaryApp.class.getModule().getDescriptor();
        return descriptor == null ? Optional.empty() : descriptor.rawVersion().flatMap(Version::parse);
    }

    /** A newer release to tell the player about, or null. */
    ReadOnlyObjectProperty<Release> updateNoticeProperty() {
        return updateNotice;
    }

    /** Opens a release's download page in the player's browser. */
    void openRelease(Release release) {
        getHostServices().showDocument(release.page().toString());
    }

    /** Stops telling the player about a release; they hear about the next one. */
    void setAsideRelease(Release release) {
        if (updates != null) {
            updates.setAside(release);
        }
        refreshUpdateNotice();
    }

    /**
     * Asks GitHub for the latest release in the background, if the player allows it and a day has
     * passed since the last answer. Being offline is not an error: the next start asks again.
     */
    private void checkForUpdates() {
        UpdateCheck check = updates;
        if (check == null || !settings.get().checkForUpdates() || !check.due()) {
            return;
        }
        Thread.ofVirtual().name("lapidary-update-check").start(() -> {
            try {
                Optional<Release> latest = ReleaseFeed.github(RELEASES, check.current()).latest();
                Platform.runLater(() -> {
                    check.record(latest);
                    refreshUpdateNotice();
                });
            } catch (IOException e) {
                LOG.log(Level.FINE, "Could not find out whether a new version is out", e);
            }
        });
    }

    private void refreshUpdateNotice() {
        boolean wanted = updates != null && settings.get().checkForUpdates();
        updateNotice.set(wanted ? updates.notice().orElse(null) : null);
    }

    // ------------------------------------------------------------------ screens

    void showMenu() {
        runCleanup();
        setContent(new MenuView(this).view(), MusicTheme.MENU);
    }

    void showLocalSetup() {
        runCleanup();
        setContent(new LocalSetupView(this).view(), MusicTheme.MENU);
    }

    void showHostLobby() {
        runCleanup();
        HostLobbyView lobby = new HostLobbyView(this);
        setContent(lobby.view(), MusicTheme.MENU);
    }

    void showJoin() {
        runCleanup();
        setContent(new JoinView(this).view(), MusicTheme.MENU);
    }

    void showOnline() {
        runCleanup();
        setContent(new OnlineView(this).view(), MusicTheme.MENU);
    }

    /** Reconnects to an online game whose connection was lost, to take the player's seat back. */
    void rejoinOnline(OnlineClient server, String code, String token) {
        runCleanup();
        setContent(new OnlineView(this).rejoinView(server, code, token), MusicTheme.MENU);
    }

    /**
     * Tells the player the connection to an online game was lost and asks whether to rejoin.
     *
     * @return whether they chose to
     */
    boolean askToRejoin(String reason) {
        ButtonType rejoin = new ButtonType("Rejoin", ButtonBar.ButtonData.OK_DONE);
        ButtonType leave = new ButtonType("Leave the game", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert alert = new Alert(Alert.AlertType.WARNING, reason + "\n\nRejoin to take your seat back and carry on "
                + "where you left off. Until you do, a computer player may play it for you.", rejoin, leave);
        alert.initOwner(stage);
        alert.setHeaderText("The connection to the server was lost");
        return alert.showAndWait().filter(button -> button == rejoin).isPresent();
    }

    // ------------------------------------------------------------------ the Claude assistant

    AssistantConfig assistantConfig() {
        return assistant.get();
    }

    ReadOnlyObjectProperty<AssistantConfig> assistantProperty() {
        return assistant;
    }

    void updateAssistant(UnaryOperator<AssistantConfig> change) {
        AssistantConfig now = change.apply(assistant.get());
        assistantStore.save(now);
        assistant.set(now);
    }

    /** Whether Claude has credentials to try: a key in the settings or in the environment. */
    boolean assistantReady() {
        return assistant.get().key().isPresent() || !System.getenv().getOrDefault("ANTHROPIC_API_KEY", "").isBlank();
    }

    /** Claude, as the assistant's settings say at the moment each question is asked. */
    LanguageModel assistantModel() {
        return (prompt, onText) -> claude().answer(prompt, onText);
    }

    private synchronized Claude claude() throws AssistantException {
        AssistantConfig config = assistant.get();
        if (claude == null || !config.equals(claudeFor)) {
            closeClaude();
            try {
                claude = Claude.connect(config.key(), config.model());
            } catch (RuntimeException e) {
                throw new AssistantException(AssistantException.Kind.NO_CREDENTIALS,
                        "No Claude API key: add one in the assistant's settings.", e);
            }
            claudeFor = config;
        }
        return claude;
    }

    private synchronized void closeClaude() {
        if (claude != null) {
            claude.close();
            claude = null;
        }
    }

    void showAssistantSettings() {
        AssistantSettingsDialog.show(this);
    }

    void showSettings() {
        SettingsDialog.show(this);
    }

    void showStatistics() {
        StatisticsDialog.show(this);
    }

    /** Lets the current screen register what must be released when it goes away. */
    void setCleanup(Runnable action) {
        cleanup = Objects.requireNonNull(action);
    }

    // ------------------------------------------------------------------ games on this computer

    /** The unfinished game that can be resumed, if any. */
    Optional<SavedGame> savedGame() {
        return saveSlot.load();
    }

    /**
     * Starts an offline game: hot-seat people and computer players on this machine. An unfinished
     * game is replaced, after asking.
     */
    void startLocalGame(GameMode mode, List<Seat> seats) {
        if (saveSlot.exists() && !confirm("Start a new game",
                "Starting a new game replaces your unfinished game. Start anyway?")) {
            return;
        }
        runCleanup();
        LocalSession<?, ?> session = new LocalSession<>(Rulesets.of(mode), seats, new SecureRandom().nextLong(),
                settings.get().computerPace().delay());
        launchLocal(session, () -> startLocalGame(mode, seats));
    }

    /** Continues the saved game; a save that no longer replays is removed. */
    void resumeSavedGame() {
        Optional<SavedGame> saved = saveSlot.load();
        if (saved.isEmpty()) {
            showMenu();
            return;
        }
        LocalSession<?, ?> session;
        try {
            session = saved.get().restore(settings.get().computerPace().delay());
        } catch (IllegalArgumentException e) {
            LOG.log(Level.WARNING, "Could not restore the saved game", e);
            saveSlot.clear();
            Alert alert = new Alert(Alert.AlertType.ERROR,
                    "Your unfinished game could not be restored, so it has been removed.", ButtonType.OK);
            alert.initOwner(stage);
            alert.setHeaderText("Cannot resume");
            alert.showAndWait();
            showMenu();
            return;
        }
        runCleanup();
        GameMode mode = saved.get().mode();
        List<Seat> seats = saved.get().seats();
        launchLocal(session, () -> startLocalGame(mode, seats));
    }

    /** Shows a local game, keeps it saved after every move and starts it. */
    private void launchLocal(LocalSession<?, ?> session, GameView.Rematch rematch) {
        FxSessionBridge<?, ?> bridge = bridge(session);
        AutoSaver<?, ?> saver = AutoSaver.attach(session, saveSlot);
        showGame(bridge, () -> {
            session.close();
            saver.close();
        }, rematch);
        session.start();
    }

    /**
     * Subscribes to a session of any game; call it before the session can play a move, so the
     * screen misses nothing.
     */
    static FxSessionBridge<?, ?> bridge(GameSession<?, ?> session) {
        return switch (session.ruleset().mode().family()) {
            case CLASSIC -> new FxSessionBridge<>(Rulesets.classic(session));
            case DUEL -> new FxSessionBridge<>(Rulesets.duel(session));
        };
    }

    /** Shows a running game. The bridge must already be subscribed to the session. */
    void showGame(FxSessionBridge<?, ?> bridge, Runnable release, GameView.Rematch rematch) {
        showGame(bridge, release, rematch, null);
    }

    /**
     * Shows a running game. The bridge must already be subscribed to the session.
     *
     * @param rejoin offered when the connection to an online game is lost; null for other games
     */
    void showGame(FxSessionBridge<?, ?> bridge, Runnable release, GameView.Rematch rematch, Runnable rejoin) {
        GameSession<?, ?> session = bridge.session();
        SessionListener<?, ?> recorder = recordResults(session);
        runningLocal = session instanceof LocalSession<?, ?> local ? local : null;
        Runnable stopRecording = () -> removeListener(session, recorder);
        Runnable onLeave = () -> {
            cleanup = () -> { };
            runningLocal = null;
            stopRecording.run();
            release.run();
        };
        Parent view = switch (session.ruleset().mode().family()) {
            case CLASSIC -> new GameView(this, cast(bridge), onLeave, rematch, rejoin).view();
            case DUEL -> new DuelView(this, cast(bridge), onLeave, rematch, rejoin).view();
        };
        stage.setTitle(session.ruleset().mode().describe());
        cleanup = () -> {
            runningLocal = null;
            stopRecording.run();
            bridge.detach();
            release.run();
            session.close();
            stage.setTitle("Lapidary");
        };
        setContent(view, session.ruleset().mode().family() == GameMode.Family.DUEL ? MusicTheme.DUEL : MusicTheme.TABLE);
    }

    /**
     * Adds a finished game to the statistics when exactly one person plays at this computer, so
     * hot-seat games between friends stay out of anyone's record.
     */
    private <S, M> SessionListener<S, M> recordResults(GameSession<S, M> session) {
        SessionListener<S, M> recorder = new SessionListener<>() {
            @Override
            public void turnPlayed(S before, M move, S after, List<String> log) {
                Ruleset<S, M> rules = session.ruleset();
                if (rules.isGameOver(before) || !rules.isGameOver(after)) {
                    return;
                }
                List<Seat> seats = session.seats();
                List<Integer> people = IntStream.range(0, seats.size())
                        .filter(i -> seats.get(i).kind() == SeatKind.LOCAL_HUMAN).boxed().toList();
                if (people.size() == 1) {
                    int seat = people.getFirst();
                    statisticsStore.record(rules.mode().family(), rules.winners(after).contains(seat),
                            rules.points(after, seat), rules.length(after));
                }
            }
        };
        session.addListener(recorder);
        return recorder;
    }

    @SuppressWarnings("unchecked")
    private static <S, M> void removeListener(GameSession<S, M> session, SessionListener<?, ?> listener) {
        session.removeListener((SessionListener<S, M>) listener);
    }

    /** The bridge of a game whose family was checked by the caller. */
    @SuppressWarnings("unchecked")
    private static <S, M> FxSessionBridge<S, M> cast(FxSessionBridge<?, ?> bridge) {
        return (FxSessionBridge<S, M>) bridge;
    }

    static String aiName(int seat, Difficulty difficulty) {
        String[] names = {"Agate", "Beryl", "Citrine", "Jasper"};
        return names[seat % names.length] + " (" + difficulty.label() + " AI)";
    }

    /** Asks a yes-or-no question over the window. */
    boolean confirm(String header, String question) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, question, ButtonType.YES, ButtonType.NO);
        alert.initOwner(stage);
        alert.setHeaderText(header);
        return alert.showAndWait().filter(b -> b == ButtonType.YES).isPresent();
    }

    /** How long computer players pause, per the settings. */
    Duration computerDelay() {
        return settings.get().computerPace().delay();
    }

    private void setContent(Parent parent, MusicTheme music) {
        scene.setRoot(parent);
        audio.playMusic(music);
    }

    private void runCleanup() {
        Runnable action = cleanup;
        cleanup = () -> { };
        action.run();
    }

    private static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("mac");
    }
}
