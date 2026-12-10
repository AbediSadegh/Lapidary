package dev.lapidary.ui;

import dev.lapidary.core.Gem;
import dev.lapidary.session.SavedGame;
import dev.lapidary.session.Seat;
import dev.lapidary.update.Release;
import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The start screen. */
final class MenuView {

    private final LapidaryApp app;

    MenuView(LapidaryApp app) {
        this.app = app;
    }

    Parent view() {
        HBox gems = new HBox(14);
        gems.setAlignment(Pos.CENTER);
        List<Node> bobbing = new ArrayList<>();
        for (Gem gem : Gem.values()) {
            Node node = Theme.gem(gem, 44);
            bobbing.add(node);
            gems.getChildren().add(node);
        }
        Label title = new Label("Lapidary");
        title.getStyleClass().add("menu-title");
        Label subtitle = new Label("Gather gems, build your guild, win the patrons — or face one rival in the duel.");
        subtitle.getStyleClass().add("menu-subtitle");

        TextField name = new TextField(app.playerName());
        name.setPromptText("Your name");
        name.setMaxWidth(260);
        name.textProperty().addListener((obs, old, value) -> app.setPlayerName(value));
        Label nameLabel = new Label("Your name");
        nameLabel.getStyleClass().add("field-label");
        VBox nameBox = new VBox(4, nameLabel, name);
        nameBox.setAlignment(Pos.CENTER);

        Optional<SavedGame> saved = app.savedGame();
        Button resume = menuButton(Gem.GOLD, "Resume your game", saved.map(g -> g.mode().describe() + " · "
                + g.progress() + "\n" + String.join(", ", g.seats().stream().map(Seat::name).toList()) + " · "
                + when(g.savedAt())).orElse(""));
        resume.setOnAction(e -> app.resumeSavedGame());
        resume.setVisible(saved.isPresent());
        resume.setManaged(saved.isPresent());
        Button local = menuButton(Gem.RED, "Play on this computer", "Against the computer, or hot-seat with friends");
        local.setOnAction(e -> app.showLocalSetup());
        Button first = saved.isPresent() ? resume : local;
        first.setDefaultButton(true);
        Button host = menuButton(Gem.BLUE, "Host a LAN game", "Others on your network join you");
        host.setOnAction(e -> app.showHostLobby());
        Button join = menuButton(Gem.GREEN, "Join a LAN game", "Find a game hosted on your network");
        join.setOnAction(e -> app.showJoin());
        Button online = menuButton(Gem.BLACK, "Play online", "Join or create games on a Lapidary server");
        online.setOnAction(e -> app.showOnline());
        Button rules = menuButton(Gem.WHITE, "How to play", "The complete rules");
        rules.setOnAction(e -> RulesDialog.show(app.stage()));
        Button settings = new Button("Settings");
        settings.setOnAction(e -> app.showSettings());
        Button statistics = new Button("Statistics");
        statistics.setOnAction(e -> app.showStatistics());
        Button quit = new Button("Quit");
        quit.setOnAction(e -> app.stage().close());
        HBox small = new HBox(10, settings, statistics, quit);
        small.setAlignment(Pos.CENTER);

        VBox card = new VBox(14, updateNotice(), gems, title, subtitle, nameBox, resume, local, online, host, join,
                rules, small);
        card.setAlignment(Pos.CENTER);
        card.getStyleClass().add("menu-card");
        card.setPadding(new Insets(36, 56, 36, 56));
        card.setMaxSize(560, Region.USE_PREF_SIZE);

        StackPane root = MenuScreen.wrap(card);
        ToggleButton sound = SoundToggle.create(app);
        StackPane.setAlignment(sound, Pos.TOP_RIGHT);
        StackPane.setMargin(sound, new Insets(14, 16, 0, 0));
        root.getChildren().add(sound);
        bob(root, bobbing);
        // Focus the main choice rather than the name field, so stray typing cannot rename the player.
        root.sceneProperty().addListener((obs, old, scene) -> {
            if (scene != null) {
                Platform.runLater(first::requestFocus);
            }
        });
        return root;
    }

    /** Tells the player a newer version is out, with a way to get it; hidden otherwise. */
    private Node updateNotice() {
        ReadOnlyObjectProperty<Release> notice = app.updateNoticeProperty();
        Label headline = new Label();
        headline.textProperty().bind(Bindings.createStringBinding(
                () -> notice.get() == null ? "" : "Lapidary " + notice.get().version() + " is out", notice));
        headline.getStyleClass().add("update-title");
        Label detail = new Label(LapidaryApp.ownVersion().map(v -> "You have " + v).orElse(""));
        detail.getStyleClass().add("update-detail");
        Button download = new Button("Download");
        download.getStyleClass().add("primary");
        download.setOnAction(e -> Optional.ofNullable(notice.get()).ifPresent(app::openRelease));
        Button skip = new Button("Skip this version");
        skip.setOnAction(e -> Optional.ofNullable(notice.get()).ifPresent(app::setAsideRelease));
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox box = new HBox(10, Theme.gem(Gem.GOLD, 24), new VBox(1, headline, detail), space, download, skip);
        box.setAlignment(Pos.CENTER_LEFT);
        box.getStyleClass().add("update-notice");
        box.visibleProperty().bind(notice.isNotNull());
        box.managedProperty().bind(box.visibleProperty());
        return box;
    }

    /** When a game was saved, in everyday words: "saved today at 14:32". */
    static String when(Instant savedAt) {
        ZonedDateTime time = savedAt.atZone(ZoneId.systemDefault());
        LocalDate day = time.toLocalDate();
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        String clock = time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT));
        if (day.equals(today)) {
            return "saved today at " + clock;
        }
        if (day.equals(today.minusDays(1))) {
            return "saved yesterday at " + clock;
        }
        return "saved " + time.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM));
    }

    /** Gently bobs the title gems while the screen is shown. */
    private static void bob(Node owner, List<Node> nodes) {
        AnimationTimer timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                double t = now / 1e9;
                for (int i = 0; i < nodes.size(); i++) {
                    nodes.get(i).setTranslateY(Math.sin(t * 1.6 + i * 0.7) * 4);
                }
            }
        };
        owner.sceneProperty().addListener((obs, old, scene) -> {
            if (scene == null) {
                timer.stop();
            } else {
                timer.start();
            }
        });
    }

    private static Button menuButton(Gem icon, String title, String detail) {
        Label t = new Label(title);
        t.getStyleClass().add("menu-button-title");
        Label d = new Label(detail);
        d.getStyleClass().add("menu-button-detail");
        d.setMaxWidth(390);
        HBox content = new HBox(14, Theme.gem(icon, 30), new VBox(2, t, d));
        content.setAlignment(Pos.CENTER_LEFT);
        Button button = new Button();
        button.setGraphic(content);
        button.getStyleClass().add("menu-button");
        button.setMaxWidth(Double.MAX_VALUE);
        return button;
    }
}
