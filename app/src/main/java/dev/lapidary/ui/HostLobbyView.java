package dev.lapidary.ui;

import dev.lapidary.ai.Difficulty;
import dev.lapidary.core.GameState;
import dev.lapidary.net.HostServer;
import dev.lapidary.net.HostServer.Slot;
import dev.lapidary.net.HostServer.SlotKind;
import dev.lapidary.net.Protocol;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.layout.Priority;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Hosts a LAN game: shows the address, lets the host arrange seats, and starts the game. */
final class HostLobbyView {

    private enum SeatChoice {
        OPEN("Network player", SlotKind.OPEN, Difficulty.NORMAL),
        EASY("Computer – Easy", SlotKind.AI, Difficulty.EASY),
        NORMAL("Computer – Normal", SlotKind.AI, Difficulty.NORMAL),
        HARD("Computer – Hard", SlotKind.AI, Difficulty.HARD);

        final String label;
        final SlotKind kind;
        final Difficulty difficulty;

        SeatChoice(String label, SlotKind kind, Difficulty difficulty) {
            this.label = label;
            this.kind = kind;
            this.difficulty = difficulty;
        }

        @Override
        public String toString() {
            return label;
        }

        static SeatChoice of(Slot slot) {
            if (slot.kind() != SlotKind.AI) {
                return OPEN;
            }
            return switch (slot.difficulty()) {
                case EASY -> EASY;
                case NORMAL -> NORMAL;
                case HARD -> HARD;
            };
        }
    }

    private final LapidaryApp app;
    private final GridPane seatsGrid = new GridPane();
    private final ListView<String> chat = new ListView<>();
    private final Button start = new Button("Start game");
    private final Label status = new Label();
    private final ModePicker picker;
    private Spinner<Integer> count;
    private HostServer server;
    private boolean updating;

    HostLobbyView(LapidaryApp app) {
        this.app = app;
        this.picker = new ModePicker(app.lastMode());
    }

    Parent view() {
        Label title = new Label("Host a LAN game");
        title.getStyleClass().add("screen-title");
        VBox card = new VBox(16);
        card.getStyleClass().add("menu-card");
        card.setPadding(new Insets(30, 40, 30, 40));
        card.setMaxSize(720, Region.USE_PREF_SIZE);
        StackPane root = MenuScreen.wrap(card);

        Button back = new Button("Back");
        back.setOnAction(e -> app.showMenu());

        try {
            server = openServer();
        } catch (IOException e) {
            Label error = new Label("Could not open a network port: " + e.getMessage());
            error.getStyleClass().add("error");
            card.getChildren().addAll(title, error, back);
            return root;
        }
        app.setCleanup(server::close);

        Label addresses = new Label("Others join at: " + String.join("   ", addresses(server.port())));
        addresses.getStyleClass().add("address");
        addresses.setWrapText(true);
        Label tip = new Label("Players on the same network can also find this game with “Search the network”.");
        tip.getStyleClass().add("menu-subtitle");
        tip.setWrapText(true);

        server.setMode(picker.mode());
        count = new Spinner<>(GameState.MIN_PLAYERS, picker.mode().maxPlayers(), 2);
        count.valueProperty().addListener((obs, old, value) -> {
            if (!updating) {
                server.setSeatCount(value);
            }
        });
        picker.modeProperty().addListener((obs, old, mode) -> {
            app.setLastMode(mode);
            updating = true;
            count.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                    mode.minPlayers(), mode.maxPlayers(), Math.min(mode.maxPlayers(), count.getValue())));
            updating = false;
            server.setMode(mode);
            server.setSeatCount(count.getValue());
        });
        HBox countRow = new HBox(10, new Label("Players"), count);
        countRow.setAlignment(Pos.CENTER_LEFT);

        seatsGrid.setHgap(12);
        seatsGrid.setVgap(10);

        chat.setPrefHeight(110);
        TextField chatField = new TextField();
        chatField.setPromptText("Say something to the lobby… (Enter to send)");
        chatField.setOnAction(e -> {
            String text = chatField.getText().strip();
            if (!text.isEmpty()) {
                server.sendLobbyChat(text);
                chatField.clear();
            }
        });

        start.getStyleClass().add("primary");
        start.setOnAction(e -> startGame());
        status.getStyleClass().add("hint");
        HBox buttons = new HBox(10, status, new Region(), back, start);
        HBox.setHgrow(buttons.getChildren().get(1), Priority.ALWAYS);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        Label game = new Label("Game");
        game.getStyleClass().add("field-label");
        card.getChildren().addAll(title, addresses, tip, game, picker.view(), countRow, seatsGrid,
                new Label("Lobby chat"), chat, chatField, buttons);

        server.addLobbyListener(new HostServer.LobbyListener() {
            @Override
            public void lobbyChanged(List<Slot> slots) {
                Platform.runLater(() -> showSlots(slots));
            }

            @Override
            public void chat(String from, String text) {
                Platform.runLater(() -> chat.getItems().add(from.isEmpty() ? "• " + text : from + ": " + text));
            }
        });
        return root;
    }

    private HostServer openServer() throws IOException {
        String name = app.playerName();
        try {
            return new HostServer(name, Protocol.DEFAULT_PORT, Protocol.DISCOVERY_PORT, app.computerDelay());
        } catch (IOException busy) {
            // The usual port is taken (perhaps by another game): let the system pick one.
            return new HostServer(name, 0, Protocol.DISCOVERY_PORT, app.computerDelay());
        }
    }

    private void showSlots(List<Slot> slots) {
        if (server == null) {
            return;
        }
        updating = true;
        seatsGrid.getChildren().clear();
        for (int i = 0; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            Label seat = new Label("Seat " + (i + 1));
            seat.getStyleClass().add("field-label");
            Label who = new Label(switch (slot.kind()) {
                case HOST -> slot.name() + " (you, starts)";
                case OPEN -> "waiting for a player…";
                case REMOTE -> slot.name() + " (joined)";
                case AI -> slot.name();
            });
            who.getStyleClass().add(slot.kind() == SlotKind.OPEN ? "waiting" : "seat-name");
            if (i == 0) {
                seatsGrid.addRow(i, seat, who);
                continue;
            }
            ComboBox<SeatChoice> choice = new ComboBox<>();
            choice.getItems().addAll(SeatChoice.values());
            choice.setValue(SeatChoice.of(slot));
            int index = i;
            choice.valueProperty().addListener((obs, old, value) -> {
                if (!updating && value != null) {
                    server.configureSeat(index, value.kind, value.difficulty);
                }
            });
            seatsGrid.addRow(i, seat, who, choice);
        }
        boolean ready = server.canStart();
        start.setDisable(!ready);
        status.setText(ready ? "Everyone is seated." : "Waiting for players to join…");
        updating = false;
    }

    private void startGame() {
        HostServer host = server;
        List<FxSessionBridge<?, ?>> bridge = new ArrayList<>(1);
        var session = host.startGame(s -> bridge.add(LapidaryApp.bridge(s)));
        app.setCleanup(() -> { });
        app.showGame(bridge.getFirst(), () -> {
            session.close();
            host.close();
        }, null);
    }

    private static List<String> addresses(int port) {
        List<String> result = new ArrayList<>();
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback() || nic.isVirtual()) {
                    continue;
                }
                for (InetAddress address : Collections.list(nic.getInetAddresses())) {
                    if (address instanceof Inet4Address) {
                        result.add(address.getHostAddress() + ":" + port);
                    }
                }
            }
        } catch (SocketException e) {
            // fall through to the loopback address
        }
        if (result.isEmpty()) {
            result.add("127.0.0.1:" + port);
        }
        return result;
    }
}
