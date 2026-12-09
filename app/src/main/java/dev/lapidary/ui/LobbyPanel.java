package dev.lapidary.ui;

import dev.lapidary.net.NetworkClient;
import dev.lapidary.session.GameMode;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.function.Consumer;

/**
 * The seats and chat of a game being joined, on the LAN or online, while it waits to start. Call
 * its methods on the JavaFX thread.
 */
final class LobbyPanel {

    private final ListView<String> seats = new ListView<>();
    private final ListView<String> chat = new ListView<>();
    private final TextField chatField = new TextField();
    private Consumer<String> sender = text -> { };
    private int mySeat = -1;

    LobbyPanel() {
        seats.setPrefHeight(118);
        seats.setPlaceholder(new Label("Not connected."));
        chat.setPrefHeight(110);
        chat.setPlaceholder(new Label("No messages yet."));
        chatField.setPromptText("Say something to the lobby… (Enter to send)");
        chatField.setDisable(true);
        chatField.setOnAction(e -> {
            String text = chatField.getText().strip();
            if (!text.isEmpty()) {
                sender.accept(text);
                chatField.clear();
            }
        });
    }

    Node view() {
        Label title = new Label("Lobby");
        title.getStyleClass().add("field-label");
        return new VBox(8, title, seats, chat, chatField);
    }

    /** Connected with a seat: chat goes to the given sender. */
    void joined(int seat, Consumer<String> chatSender) {
        mySeat = seat;
        sender = chatSender;
        chatField.setDisable(false);
    }

    void showSeats(GameMode mode, List<NetworkClient.LobbyEntry> entries) {
        seats.getItems().clear();
        seats.getItems().add("Game: " + mode.describe());
        for (int i = 0; i < entries.size(); i++) {
            seats.getItems().add("Seat " + (i + 1) + ": " + describe(entries.get(i), i == mySeat));
        }
    }

    void addChat(String from, String text) {
        chat.getItems().add(from.isEmpty() ? "• " + text : from + ": " + text);
        chat.scrollTo(chat.getItems().size() - 1);
    }

    /** Disconnected: nothing to show or send. */
    void clear() {
        mySeat = -1;
        sender = text -> { };
        chatField.setDisable(true);
        seats.getItems().clear();
    }

    private static String describe(NetworkClient.LobbyEntry entry, boolean me) {
        return switch (entry.kind()) {
            case "OPEN" -> "open seat";
            case "HOST" -> entry.name() + " (host)";
            case "AI" -> entry.name() + " (computer)";
            default -> me ? entry.name() + " (you)" : entry.name();
        };
    }
}
