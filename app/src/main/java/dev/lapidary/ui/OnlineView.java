package dev.lapidary.ui;

import dev.lapidary.net.ClientSession;
import dev.lapidary.net.NetworkClient;
import dev.lapidary.online.GameSummary;
import dev.lapidary.online.NewGame;
import dev.lapidary.online.OnlineClient;
import dev.lapidary.online.ServerAddress;
import dev.lapidary.online.ServerInfo;
import dev.lapidary.session.GameMode;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Plays on an online server: connect to it, pick a game from its list, join one by its code or
 * create one, then wait in its lobby until it starts. A player whose connection was lost takes their
 * seat back here too. Server calls run on virtual threads; their results come back on the JavaFX
 * thread.
 */
final class OnlineView {

    private static final Duration REFRESH = Duration.seconds(5);

    private final LapidaryApp app;
    private final VBox card = new VBox(12);
    private final TextField address = new TextField();
    private final Button connect = new Button("Connect");
    private final Label status = new Label();
    private final ListView<GameSummary> games = new ListView<>();
    private final Button join = new Button("Join");
    private final TextField code = new TextField();
    private final Button joinCode = new Button("Join with code");
    private final Button create = new Button("Create a game…");
    private final Button rejoinLast = new Button();
    private final Label roomTitle = new Label();
    private final Label roomStatus = new Label();
    private final LobbyPanel lobby = new LobbyPanel();
    private final Timeline refresher = new Timeline(new KeyFrame(REFRESH, e -> refresh()));
    private final AtomicBoolean refreshing = new AtomicBoolean();

    /** The server connected to, if any. Only touched on the JavaFX thread. */
    private OnlineClient online;
    /** What that server said about itself when connected. */
    private ServerInfo info;
    /** The game being joined, until it starts or the player leaves. Only touched on the JavaFX thread. */
    private Room current;

    OnlineView(LapidaryApp app) {
        this.app = app;
    }

    /** The screen, connecting to the last server used. */
    Parent view() {
        Parent root = build();
        showBrowser();
        if (!address.getText().isBlank()) {
            connect();
        }
        return root;
    }

    /** The screen, taking back the player's seat in a game whose connection was lost. */
    Parent rejoinView(OnlineClient server, String gameCode, String token) {
        Parent root = build();
        rejoin(server, gameCode, token);
        return root;
    }

    private Parent build() {
        card.getStyleClass().add("menu-card");
        card.setPadding(new Insets(30, 40, 30, 40));
        card.setMaxSize(760, Region.USE_PREF_SIZE);
        StackPane root = MenuScreen.wrap(card);

        address.setText(app.lastServer());
        address.setPromptText("server address, e.g. games.example.com or 192.168.1.20:"
                + ServerAddress.DEFAULT_PORT);
        HBox.setHgrow(address, Priority.ALWAYS);
        connect.getStyleClass().add("primary");
        connect.setDefaultButton(true);
        connect.setOnAction(e -> connect());
        status.getStyleClass().add("hint");
        status.setWrapText(true);

        games.setPrefHeight(210);
        games.setPlaceholder(new Label("Connect to a server to see its games."));
        games.setCellFactory(list -> new GameCell());
        games.getSelectionModel().selectedItemProperty().addListener((obs, old, game) -> updateButtons());
        games.setOnMouseClicked(e -> {
            GameSummary game = games.getSelectionModel().getSelectedItem();
            if (e.getClickCount() == 2 && game != null && game.joinable()) {
                joinGame(game.code());
            }
        });
        join.setOnAction(e -> {
            GameSummary game = games.getSelectionModel().getSelectedItem();
            if (game != null) {
                joinGame(game.code());
            }
        });
        code.setPromptText("Game code");
        code.setPrefColumnCount(8);
        code.textProperty().addListener((obs, old, text) -> updateButtons());
        code.setOnAction(e -> joinGame(code.getText()));
        joinCode.setOnAction(e -> joinGame(code.getText()));
        create.setOnAction(e -> createGame());
        rejoinLast.getStyleClass().add("primary");
        rejoinLast.managedProperty().bind(rejoinLast.visibleProperty());
        rejoinLast.setVisible(false);

        refresher.setCycleCount(Timeline.INDEFINITE);
        app.setCleanup(this::leaveAll);
        return root;
    }

    // ------------------------------------------------------------------ the server's games

    private void showBrowser() {
        Label title = new Label("Play online");
        title.getStyleClass().add("screen-title");
        Label serverLabel = new Label("Server");
        serverLabel.getStyleClass().add("field-label");
        Label gamesLabel = new Label("Games");
        gamesLabel.getStyleClass().add("field-label");
        Region grow = new Region();
        HBox.setHgrow(grow, Priority.ALWAYS);
        HBox gameButtons = new HBox(10, join, create, rejoinLast, grow, code, joinCode);
        gameButtons.setAlignment(Pos.CENTER_LEFT);
        Button back = new Button("Back");
        back.setOnAction(e -> app.showMenu());
        HBox buttons = new HBox(10, back);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        card.getChildren().setAll(title, serverLabel, new HBox(10, address, connect), status, gamesLabel, games,
                gameButtons, buttons);
        connect.setDefaultButton(true);
        updateButtons();
        if (online != null) {
            refresher.play();
        }
    }

    private void connect() {
        ServerAddress server;
        try {
            server = ServerAddress.parse(address.getText());
        } catch (IllegalArgumentException e) {
            status.setText(e.getMessage());
            return;
        }
        OnlineClient candidate = new OnlineClient(server);
        // Until the new server answers, nothing may act on the old one.
        online = null;
        refresher.stop();
        games.getItems().clear();
        rejoinLast.setVisible(false);
        updateButtons();
        connect.setDisable(true);
        status.setText("Connecting to " + server + "…");
        call(candidate::info, answer -> {
            online = candidate;
            info = answer;
            app.setLastServer(server.toString());
            address.setText(server.toString());
            connect.setDisable(false);
            status.setText(describe(answer));
            games.setPlaceholder(new Label("No public games right now. Create one, or join a friend's with its code."));
            refresh();
            refresher.play();
            updateButtons();
            offerRejoin(candidate);
        }, problem -> {
            connect.setDisable(false);
            status.setText(problem);
        });
    }

    /**
     * If the player sat in a game on this server that is still going, for example before the game
     * crashed or was closed, offers to take the seat back.
     */
    private void offerRejoin(OnlineClient server) {
        Optional<LapidaryApp.OnlineSeat> seat = app.lastOnlineSeat()
                .filter(s -> s.server().equals(server.address().toString()));
        if (seat.isEmpty()) {
            return;
        }
        call(() -> server.game(seat.get().code()), game -> {
            if (server == online && game.status() == GameSummary.Status.PLAYING) {
                rejoinLast.setText("Rejoin your game " + game.code());
                rejoinLast.setOnAction(e -> rejoin(server, game.code(), seat.get().token()));
                rejoinLast.setVisible(true);
            }
        }, problem -> { }); // the game is gone, or the server busy: nothing to offer
    }

    private void refresh() {
        OnlineClient server = online;
        if (server == null || !refreshing.compareAndSet(false, true)) {
            return;
        }
        call(server::games, list -> {
            refreshing.set(false);
            if (server != online) {
                return;
            }
            String selected = Optional.ofNullable(games.getSelectionModel().getSelectedItem())
                    .map(GameSummary::code).orElse(null);
            games.getItems().setAll(list);
            list.stream().filter(g -> g.code().equals(selected)).findFirst()
                    .ifPresent(g -> games.getSelectionModel().select(g));
            updateButtons();
        }, problem -> {
            refreshing.set(false);
            status.setText(problem);
        });
    }

    private void createGame() {
        OnlineClient server = online;
        if (server == null) {
            return;
        }
        Optional<NewGame> request = CreateGameDialog.show(app, info != null && info.commentary());
        if (request.isEmpty()) {
            return;
        }
        create.setDisable(true);
        status.setText("Creating the game…");
        call(() -> server.create(request.get()), game -> {
            create.setDisable(false);
            joinGame(game.code());
        }, problem -> {
            create.setDisable(false);
            status.setText(problem);
        });
    }

    private void updateButtons() {
        GameSummary selected = games.getSelectionModel().getSelectedItem();
        boolean connected = online != null;
        join.setDisable(!connected || selected == null || !selected.joinable());
        create.setDisable(!connected);
        joinCode.setDisable(!connected || code.getText().isBlank());
    }

    // ------------------------------------------------------------------ one game's lobby

    private void joinGame(String gameCode) {
        OnlineClient server = online;
        if (server == null || gameCode == null || gameCode.isBlank()) {
            return;
        }
        String normalised = OnlineClient.normalise(gameCode);
        refresher.stop();
        leaveGame();
        showRoom(normalised, server);
        Room room = new Room(server, normalised, false);
        current = room;
        String name = app.playerName();
        call(() -> server.join(normalised, name, room), room::connected, problem -> {
            if (current == room) {
                current = null;
                showBrowser();
                status.setText(problem);
            }
        });
    }

    /** Takes back the player's seat in a running game, with the token the server gave on joining. */
    private void rejoin(OnlineClient server, String gameCode, String token) {
        online = server;
        address.setText(server.address().toString());
        refresher.stop();
        leaveGame();
        showRoom(gameCode, server);
        roomStatus.setText("Rejoining the game…");
        Room room = new Room(server, gameCode, true);
        current = room;
        call(() -> server.rejoin(gameCode, token, room), room::connected, problem -> {
            if (current == room) {
                current = null;
                showBrowser();
                status.setText("Could not rejoin: " + problem);
                refresh();
                refresher.play();
            }
        });
    }

    private void showRoom(String gameCode, OnlineClient server) {
        Label title = new Label("Play online");
        title.getStyleClass().add("screen-title");
        roomTitle.setText("Game " + gameCode + " on " + server.address());
        roomTitle.getStyleClass().setAll("label", "field-label");
        Label share = new Label("Friends join with the code " + gameCode + ".");
        share.getStyleClass().add("menu-subtitle");
        roomStatus.setText("Joining…");
        roomStatus.getStyleClass().setAll("label", "hint");
        roomStatus.setWrapText(true);
        lobby.clear();
        Button leave = new Button("Leave");
        leave.setOnAction(e -> {
            leaveGame();
            showBrowser();
            refresh();
        });
        HBox buttons = new HBox(10, leave);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        card.getChildren().setAll(title, roomTitle, share, roomStatus, lobby.view(), buttons);
    }

    /** Leaves the game being joined, if any; what it sends afterwards is ignored. */
    private void leaveGame() {
        Room room = current;
        current = null;
        if (room != null) {
            room.leave();
        }
        lobby.clear();
    }

    private void leaveAll() {
        refresher.stop();
        leaveGame();
    }

    /**
     * One attempt to join or rejoin a game. Its events arrive on the network thread and are acted
     * on, on the JavaFX thread, only while it is still the current attempt.
     */
    private final class Room implements NetworkClient.Listener {
        private final OnlineClient server;
        private final String gameCode;
        private final boolean rejoining;
        /** Set once connected; read on any thread. */
        private volatile NetworkClient client;
        private volatile boolean left;

        Room(OnlineClient server, String gameCode, boolean rejoining) {
            this.server = server;
            this.gameCode = gameCode;
            this.rejoining = rejoining;
        }

        /** On the JavaFX thread, once the connection is open. */
        void connected(NetworkClient joined) {
            client = joined;
            if (left) {
                joined.close();
            }
        }

        void leave() {
            left = true;
            NetworkClient joined = client;
            if (joined != null) {
                joined.close();
            }
        }

        private void onFx(Runnable action) {
            Platform.runLater(() -> {
                if (current == this) {
                    action.run();
                }
            });
        }

        private void sendChat(String text) {
            NetworkClient joined = client;
            if (joined != null) {
                joined.sendChat(text);
            }
        }

        @Override
        public void welcomed(int seat) {
            onFx(() -> {
                roomStatus.setText("You have seat " + (seat + 1) + ". The game starts when every seat is taken.");
                lobby.joined(seat, this::sendChat);
            });
        }

        @Override
        public void lobbyChanged(GameMode mode, List<NetworkClient.LobbyEntry> entries) {
            onFx(() -> lobby.showSeats(mode, entries));
        }

        @Override
        public void rejected(String reason) {
            onFx(() -> {
                current = null;
                if (rejoining) {
                    app.forgetLastOnlineSeat(); // the seat is no longer there to take back
                }
                showBrowser();
                status.setText((rejoining ? "Could not rejoin: " : "Could not join: ") + reason);
                refresh();
                refresher.play();
            });
        }

        @Override
        public void started(ClientSession<?, ?> session) {
            // Subscribe on this network thread, before the next message is read.
            FxSessionBridge<?, ?> bridge = LapidaryApp.bridge(session);
            Optional<String> token = session.rejoinToken();
            Platform.runLater(() -> {
                if (current != this) {
                    session.close(); // the player left just as the game began
                    return;
                }
                current = null; // the game screen owns the connection now
                refresher.stop();
                app.setCleanup(() -> { });
                Runnable rejoin = null;
                if (token.isPresent()) {
                    String secret = token.get();
                    app.setLastOnlineSeat(new LapidaryApp.OnlineSeat(server.address().toString(), gameCode, secret));
                    rejoin = () -> app.rejoinOnline(server, gameCode, secret);
                }
                app.showGame(bridge, session::close, null, rejoin);
            });
        }

        @Override
        public void chat(String from, String text) {
            onFx(() -> lobby.addChat(from, text));
        }

        @Override
        public void disconnected(String reason) {
            onFx(() -> {
                current = null;
                showBrowser();
                status.setText("Disconnected: " + reason);
                refresh();
            });
        }
    }

    // ------------------------------------------------------------------ helpers

    /** Something that talks to the server. */
    @FunctionalInterface
    private interface ServerCall<T> {
        T run() throws IOException;
    }

    /** Runs a server call off the JavaFX thread and hands its result, or a problem, back to it. */
    private static <T> void call(ServerCall<T> request, Consumer<T> done, Consumer<String> failed) {
        Thread.ofVirtual().start(() -> {
            try {
                T result = request.run();
                Platform.runLater(() -> done.accept(result));
            } catch (IOException | RuntimeException e) {
                // Report anything that goes wrong, so the screen never waits for an answer that will not come.
                String message = e.getMessage() == null || e.getMessage().isBlank() ? e.toString() : e.getMessage();
                Platform.runLater(() -> failed.accept(message));
            }
        });
    }

    private static String describe(ServerInfo info) {
        return "Connected to " + info.name() + " · " + info.games() + (info.games() == 1 ? " game · " : " games · ")
                + info.players() + (info.players() == 1 ? " player online" : " players online");
    }

    /** A game in the server's list: its title and code, then what it is and who is in it. */
    private static final class GameCell extends ListCell<GameSummary> {
        @Override
        protected void updateItem(GameSummary game, boolean empty) {
            super.updateItem(game, empty);
            if (empty || game == null) {
                setText(null);
                setGraphic(null);
                return;
            }
            Label title = new Label(game.title());
            title.getStyleClass().add("online-game-title");
            Label code = new Label(game.code());
            code.getStyleClass().add("online-game-code");
            HBox heading = new HBox(12, title, code);
            heading.setAlignment(Pos.BASELINE_LEFT);
            String what = game.gameMode().map(GameMode::describe).orElse(game.mode());
            long people = game.seats().stream().filter(s -> s.kind() == GameSummary.SeatKind.PERSON).count();
            long computers = game.seats().stream().filter(s -> s.kind() == GameSummary.SeatKind.COMPUTER).count();
            String seats = people + " of " + (people + game.openSeats()) + (people + game.openSeats() == 1
                    ? " person" : " people") + (computers > 0 ? " + " + computers + " computer" + (computers == 1
                    ? "" : "s") : "");
            String state = switch (game.status()) {
                case WAITING -> game.openSeats() == 1 ? "waiting for 1 more" : "waiting for " + game.openSeats() + " more";
                case PLAYING -> "playing";
                case FINISHED -> "finished";
            };
            Label detail = new Label(what + "  ·  " + seats + "  ·  " + state
                    + (game.commentary() ? "  ·  live commentary" : ""));
            detail.getStyleClass().add("online-game-detail");
            VBox box = new VBox(2, heading, detail);
            box.getStyleClass().add("online-game");
            box.setOpacity(game.joinable() ? 1 : 0.55);
            setText(null);
            setGraphic(box);
        }
    }
}
