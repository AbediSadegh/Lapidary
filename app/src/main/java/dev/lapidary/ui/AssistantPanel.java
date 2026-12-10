package dev.lapidary.ui;

import dev.lapidary.assistant.Analyst;
import dev.lapidary.assistant.AssistantException;
import dev.lapidary.assistant.Coach;
import dev.lapidary.assistant.Table;
import dev.lapidary.session.GameSession;
import dev.lapidary.session.LocalSession;
import dev.lapidary.session.Seat;
import dev.lapidary.session.SeatKind;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Claude beside a game played at this computer, in a tab next to the log: the coach when one person
 * plays the computer, the analyst when several people share the screen. Online and LAN games have
 * neither. Questions are answered on a virtual thread, and the answer appears as it is written.
 */
final class AssistantPanel {

    private static final Logger LOG = Logger.getLogger(AssistantPanel.class.getName());
    /** How many of the log's latest lines go with a question. */
    private static final int RECENT = 16;
    /** How the coach's tips start in the log; they are not turns, so they stay out of what Claude is told. */
    static final String TIP = "Coach: ";

    /** Which part Claude plays beside this game. */
    enum Role {
        COACH("Coach"),
        ANALYST("Analyst");

        final String title;

        Role(String title) {
            this.title = title;
        }
    }

    /** The log for the game's side column, with the assistant's tab beside it if the game has one. */
    record Side(Region region, AssistantPanel panel) {
    }

    /** A question to Claude, asked on a virtual thread about a moment of the game. */
    @FunctionalInterface
    private interface Request {
        String ask(Table table, Consumer<String> onText) throws AssistantException;
    }

    private final LapidaryApp app;
    private final Role role;
    private final GameSession<?, ?> session;
    private final ListView<GameView.LogEntry> log;
    private final int viewer;
    private final Coach coach;
    private final Analyst analyst;

    private final VBox history = new VBox(12);
    private final ScrollPane scroll = new ScrollPane(history);
    private final TextField question = new TextField();
    private final Button ask = new Button("Ask");
    private final Label status = new Label();
    private final List<Button> actions = new ArrayList<>();
    private boolean busy;
    private boolean tipping;

    private AssistantPanel(LapidaryApp app, Role role, GameSession<?, ?> session, ListView<GameView.LogEntry> log) {
        this.app = app;
        this.role = role;
        this.session = session;
        this.log = log;
        List<Seat> seats = session.seats();
        int here = -1;
        for (int i = 0; i < seats.size() && here < 0; i++) {
            if (seats.get(i).kind() == SeatKind.LOCAL_HUMAN) {
                here = i;
            }
        }
        this.viewer = role == Role.COACH ? here : Table.EVERYONE;
        this.coach = role == Role.COACH ? new Coach(app.assistantModel(), session.ruleset().mode()) : null;
        this.analyst = role == Role.ANALYST ? new Analyst(app.assistantModel(), session.ruleset().mode()) : null;
    }

    /**
     * The role a game gets: only a game this computer runs has one. A game joined over the network
     * has none, even against the host's computer players alone; online, the server may comment.
     *
     * @param runHere whether this computer runs the game, rather than following a host's
     */
    static Optional<Role> roleFor(boolean runHere, List<Seat> seats) {
        long here = seats.stream().filter(s -> s.kind() == SeatKind.LOCAL_HUMAN).count();
        boolean networked = seats.stream().anyMatch(s -> s.kind() == SeatKind.REMOTE);
        if (!runHere || networked || here == 0) {
            return Optional.empty();
        }
        return Optional.of(here == 1 ? Role.COACH : Role.ANALYST);
    }

    /** The side column's log, with the assistant's tab beside it when the game has a role for one. */
    static Side attach(LapidaryApp app, GameSession<?, ?> session, ListView<GameView.LogEntry> log) {
        Optional<Role> role = roleFor(session instanceof LocalSession<?, ?>, session.seats());
        if (role.isEmpty()) {
            return new Side(log, null);
        }
        AssistantPanel panel = new AssistantPanel(app, role.get(), session, log);
        TabPane tabs = new TabPane(new Tab("Log", log), new Tab(role.get().title, panel.view()));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getStyleClass().add("side-tabs");
        return new Side(tabs, panel);
    }

    private Node view() {
        Label title = new Label(role == Role.COACH ? "Your coach" : "The analyst");
        title.getStyleClass().add("assistant-title");
        Label model = new Label();
        model.textProperty().bind(app.assistantProperty().map(c -> c.model().label()));
        model.getStyleClass().add("assistant-model");
        HBox header = new HBox(10, title, model);
        header.setAlignment(Pos.BASELINE_LEFT);

        FlowPane quick = new FlowPane(8, 8);
        if (role == Role.COACH) {
            quick.getChildren().addAll(
                    action("What should I do?", coach::suggest),
                    action("Explain the last turn", coach::explainLastTurn),
                    action("Teach me", coach::teach));
        } else {
            quick.getChildren().addAll(
                    action("Who's ahead?", analyst::standings),
                    action("Review the last round", analyst::reviewRound),
                    action("Game report", analyst::report));
        }

        history.getStyleClass().add("assistant-history");
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("assistant-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        Label welcome = new Label(role == Role.COACH
                ? "Ask me what to do, why a move matters, or how a rule works. I see what you see."
                : "I can say who is ahead, review a round, or sum up the game, for everyone at the table.");
        welcome.setWrapText(true);
        welcome.getStyleClass().add("assistant-hint");
        history.getChildren().add(welcome);

        question.setPromptText(role == Role.COACH ? "Ask your coach…" : "Ask the analyst…");
        question.setOnAction(e -> askQuestion());
        ask.setOnAction(e -> askQuestion());
        HBox askRow = new HBox(8, question, ask);
        HBox.setHgrow(question, Priority.ALWAYS);

        status.setWrapText(true);
        status.getStyleClass().add("assistant-status");
        Button setUp = new Button("Set up…");
        setUp.setOnAction(e -> app.showAssistantSettings());
        HBox footer = new HBox(8, status, setUp);
        footer.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(status, Priority.ALWAYS);
        status.setMaxWidth(Double.MAX_VALUE);
        if (!app.assistantReady()) {
            status.setText("Add your Claude API key to ask.");
        }

        VBox root = new VBox(8, header, quick, scroll, askRow, footer);
        root.getStyleClass().add("assistant");
        return root;
    }

    private Button action(String label, Request request) {
        Button button = new Button(label);
        button.getStyleClass().add("assistant-action");
        button.setOnAction(e -> run(label, request));
        actions.add(button);
        return button;
    }

    private void askQuestion() {
        String text = question.getText().strip();
        if (text.isEmpty() || busy) {
            return;
        }
        question.clear();
        run(text, (table, onText) -> role == Role.COACH ? coach.ask(table, text, onText)
                : analyst.ask(table, text, onText));
    }

    /**
     * After each turn: the coach's tip on the player's own turns, if they asked for tips.
     *
     * @param after the game just after that turn; later turns may already have been played
     * @param toLog shows the tip in the game log as well
     */
    void afterTurn(int mover, Object after, Consumer<String> toLog) {
        if (role != Role.COACH || mover != viewer || tipping || !app.assistantConfig().tips()) {
            return;
        }
        Table table = table(after);
        tipping = true;
        Thread.ofVirtual().name("lapidary-coach-tip").start(() -> {
            try {
                String tip = coach.tip(table);
                Platform.runLater(() -> {
                    tipping = false;
                    if (!tip.isBlank()) {
                        exchange("Tip", false).setText(tip);
                        toLog.accept(tip);
                    }
                });
            } catch (AssistantException | RuntimeException e) {
                Platform.runLater(() -> {
                    tipping = false;
                    status.setText(e.getMessage());
                });
            }
        });
    }

    /** Asks on a virtual thread; the answer streams into a new entry of the history. */
    private void run(String asked, Request request) {
        if (busy) {
            return;
        }
        Table table = table(session.state());
        busy = true;
        actions.forEach(b -> b.setDisable(true));
        ask.setDisable(true);
        Label answer = exchange(asked, true);
        status.setText(role == Role.COACH ? "Your coach is thinking…" : "The analyst is thinking…");

        StringBuilder text = new StringBuilder();
        AtomicBoolean shown = new AtomicBoolean(true);
        Consumer<String> onText = piece -> {
            synchronized (text) {
                text.append(piece);
            }
            if (shown.compareAndSet(true, false)) {
                Platform.runLater(() -> {
                    shown.set(true);
                    synchronized (text) {
                        answer.setText(text.toString());
                    }
                    scroll.setVvalue(1);
                });
            }
        };
        Thread.ofVirtual().name("lapidary-assistant").start(() -> {
            String result = null;
            String problem = null;
            try {
                result = request.ask(table, onText);
            } catch (AssistantException e) {
                problem = e.getMessage();
            } catch (RuntimeException e) {
                LOG.log(Level.WARNING, "The assistant failed", e);
                problem = "Something went wrong: " + e.getMessage();
            }
            String answered = result;
            String failed = problem;
            Platform.runLater(() -> {
                busy = false;
                actions.forEach(b -> b.setDisable(false));
                ask.setDisable(false);
                if (failed == null) {
                    answer.setText(answered);
                    status.setText("");
                } else {
                    if (answer.getText().isBlank()) {
                        answer.setText("—");
                    }
                    status.setText(failed);
                }
                scroll.setVvalue(1);
            });
        });
    }

    /** Adds a question to the history and returns the label its answer goes in. */
    private Label exchange(String asked, boolean waiting) {
        Label question = new Label(asked);
        question.getStyleClass().add("assistant-question");
        question.setWrapText(true);
        Label answer = new Label(waiting ? "…" : "");
        answer.getStyleClass().add("assistant-answer");
        answer.setWrapText(true);
        answer.setMaxWidth(Double.MAX_VALUE);
        history.getChildren().add(new VBox(3, question, answer));
        scroll.setVvalue(1);
        return answer;
    }

    /** The moment as Claude is told it, built on the JavaFX thread. */
    private Table table(Object state) {
        List<Seat> seats = session.seats();
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < seats.size(); i++) {
            Seat seat = seats.get(i);
            labels.add(switch (seat.kind()) {
                case LOCAL_HUMAN -> i == viewer ? "you" : "a person at this computer";
                case AI -> "the computer (" + seat.difficulty().label() + ")";
                case REMOTE -> "a person playing over the network";
            });
        }
        List<String> lines = log.getItems().stream()
                .filter(entry -> entry.seat() != GameView.COMMENTARY)
                .map(GameView.LogEntry::text)
                .filter(text -> !text.startsWith(TIP))
                .toList();
        List<String> recent = lines.subList(Math.max(0, lines.size() - RECENT), lines.size());
        return new Table(session.ruleset().mode(), state, viewer, labels, recent);
    }
}
