package dev.lapidary.ui;

import dev.lapidary.net.ClientSession;
import dev.lapidary.net.LanDiscovery;
import dev.lapidary.net.NetworkClient;
import dev.lapidary.net.Protocol;
import dev.lapidary.session.GameMode;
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

import java.io.IOException;
import java.time.Duration;
import java.util.List;

/** Finds and joins a hosted game, then waits in the lobby until the host starts. */
final class JoinView implements NetworkClient.Listener {

    private final LapidaryApp app;
    private final ListView<LanDiscovery.HostInfo> found = new ListView<>();
    private final ListView<String> lobby = new ListView<>();
    private final ListView<String> chat = new ListView<>();
    private final TextField address = new TextField();
    private final Label status = new Label();
    private final Button connect = new Button("Join");
    private final Button search = new Button("Search the network");
    private final TextField chatField = new TextField();
    private volatile NetworkClient client;

    JoinView(LapidaryApp app) {
        this.app = app;
    }

    Parent view() {
        Label title = new Label("Join a LAN game");
        title.getStyleClass().add("screen-title");

        found.setPrefHeight(120);
        found.setPlaceholder(new Label("Press “Search the network” to look for games."));
        found.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(LanDiscovery.HostInfo item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.hostName() + "'s game  —  " + item.address() + ":"
                        + item.port() + "  (" + (item.openSeats() == 0 ? "full" : item.openSeats() + " open seat"
                        + (item.openSeats() == 1 ? "" : "s")) + ")");
            }
        });
        found.getSelectionModel().selectedItemProperty().addListener((obs, old, host) -> {
            if (host != null) {
                address.setText(host.address() + ":" + host.port());
            }
        });
        found.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && found.getSelectionModel().getSelectedItem() != null) {
                connect();
            }
        });
        search.setOnAction(e -> search());

        address.setText(app.lastHost());
        address.setPromptText("host address, e.g. 192.168.1.20 or 192.168.1.20:" + Protocol.DEFAULT_PORT);
        HBox.setHgrow(address, Priority.ALWAYS);
        connect.getStyleClass().add("primary");
        connect.setDefaultButton(true);
        connect.setOnAction(e -> connect());
        HBox addressRow = new HBox(10, address, connect);

        lobby.setPrefHeight(110);
        lobby.setPlaceholder(new Label("Not connected."));
        chat.setPrefHeight(110);
        chatField.setPromptText("Say something to the lobby… (Enter to send)");
        chatField.setDisable(true);
        chatField.setOnAction(e -> {
            NetworkClient c = client;
            String text = chatField.getText().strip();
            if (c != null && !text.isEmpty()) {
                c.sendChat(text);
                chatField.clear();
            }
        });
        status.getStyleClass().add("hint");
        status.setWrapText(true);

        Button back = new Button("Back");
        back.setOnAction(e -> app.showMenu());
        HBox buttons = new HBox(10, back);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(12, title, new HBox(10, search), found, new Label("Address"), addressRow, status,
                new Label("Lobby"), lobby, chat, chatField, buttons);
        card.getStyleClass().add("menu-card");
        card.setPadding(new Insets(30, 40, 30, 40));
        card.setMaxSize(720, Region.USE_PREF_SIZE);
        StackPane root = MenuScreen.wrap(card);
        app.setCleanup(this::disconnect);
        search();
        return root;
    }

    private void search() {
        search.setDisable(true);
        status.setText("Searching the local network…");
        Thread.ofVirtual().start(() -> {
            List<LanDiscovery.HostInfo> hosts;
            String error = null;
            try {
                hosts = LanDiscovery.discover(Protocol.DISCOVERY_PORT, Duration.ofMillis(1200));
            } catch (IOException e) {
                hosts = List.of();
                error = e.getMessage();
            }
            List<LanDiscovery.HostInfo> result = hosts;
            String problem = error;
            Platform.runLater(() -> {
                found.getItems().setAll(result);
                search.setDisable(false);
                if (client == null) {
                    status.setText(problem != null ? "Search failed: " + problem
                            : result.isEmpty() ? "No games found. You can type the host's address instead."
                            : "Found " + result.size() + " game" + (result.size() == 1 ? "" : "s") + ".");
                }
            });
        });
    }

    private void connect() {
        String text = address.getText().strip();
        if (text.isEmpty()) {
            status.setText("Enter the host's address.");
            return;
        }
        String host = text;
        int port = Protocol.DEFAULT_PORT;
        int colon = text.lastIndexOf(':');
        if (colon > 0 && text.indexOf(':') == colon) {
            host = text.substring(0, colon);
            try {
                port = Integer.parseInt(text.substring(colon + 1));
            } catch (NumberFormatException e) {
                status.setText("The port must be a number.");
                return;
            }
        }
        disconnect();
        connect.setDisable(true);
        status.setText("Connecting to " + host + ":" + port + "…");
        String name = app.playerName();
        String targetHost = host;
        int targetPort = port;
        Thread.ofVirtual().start(() -> {
            try {
                NetworkClient c = NetworkClient.connect(targetHost, targetPort, name, this);
                client = c;
                Platform.runLater(() -> app.setLastHost(text));
            } catch (IOException e) {
                Platform.runLater(() -> {
                    status.setText("Could not connect: " + e.getMessage());
                    connect.setDisable(false);
                });
            }
        });
    }

    private void disconnect() {
        NetworkClient c = client;
        client = null;
        if (c != null) {
            c.close();
        }
        chatField.setDisable(true);
        lobby.getItems().clear();
    }

    // ------------------------------------------------------------- network events

    @Override
    public void welcomed(int seat) {
        Platform.runLater(() -> {
            status.setText("You have seat " + (seat + 1) + ". Waiting for the host to start the game…");
            chatField.setDisable(false);
        });
    }

    @Override
    public void lobbyChanged(GameMode mode, List<NetworkClient.LobbyEntry> entries) {
        Platform.runLater(() -> {
            lobby.getItems().clear();
            lobby.getItems().add("Game: " + mode.describe());
            for (int i = 0; i < entries.size(); i++) {
                NetworkClient.LobbyEntry entry = entries.get(i);
                String who = switch (entry.kind()) {
                    case "HOST" -> entry.name() + " (host)";
                    case "OPEN" -> "open seat";
                    case "AI" -> entry.name();
                    default -> entry.name();
                };
                lobby.getItems().add("Seat " + (i + 1) + ": " + who);
            }
        });
    }

    @Override
    public void rejected(String reason) {
        client = null;
        Platform.runLater(() -> {
            status.setText("The host turned you away: " + reason);
            connect.setDisable(false);
        });
    }

    @Override
    public void started(ClientSession<?, ?> session) {
        // Subscribe on this network thread, before the next message is read.
        FxSessionBridge<?, ?> bridge = LapidaryApp.bridge(session);
        Platform.runLater(() -> {
            client = null; // the game screen owns the connection now
            app.setCleanup(() -> { });
            app.showGame(bridge, session::close, null);
        });
    }

    @Override
    public void chat(String from, String text) {
        Platform.runLater(() -> chat.getItems().add(from.isEmpty() ? "• " + text : from + ": " + text));
    }

    @Override
    public void disconnected(String reason) {
        client = null;
        Platform.runLater(() -> {
            status.setText("Disconnected: " + reason);
            connect.setDisable(false);
            chatField.setDisable(true);
            lobby.getItems().clear();
        });
    }
}
