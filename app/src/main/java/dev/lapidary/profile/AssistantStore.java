package dev.lapidary.profile;

import dev.lapidary.assistant.ClaudeModel;

import java.util.Objects;
import java.util.prefs.Preferences;

/**
 * Keeps the Claude assistant's setup in the user's preferences store, apart from the other
 * settings. The API key is kept as given, readable by this user only, as other settings are.
 */
public final class AssistantStore {

    private static final String API_KEY = "apiKey";
    private static final String MODEL = "model";
    private static final String TIPS = "tips";

    private final Preferences node;

    public AssistantStore(Preferences node) {
        this.node = Objects.requireNonNull(node);
    }

    /** The store for this user. */
    public static AssistantStore standard() {
        return new AssistantStore(Preferences.userRoot().node("dev/lapidary/assistant"));
    }

    public AssistantConfig load() {
        AssistantConfig d = AssistantConfig.DEFAULTS;
        return new AssistantConfig(
                node.get(API_KEY, d.apiKey()),
                ClaudeModel.byId(node.get(MODEL, d.model().id())).orElse(d.model()),
                node.getBoolean(TIPS, d.tips()));
    }

    public void save(AssistantConfig config) {
        if (config.apiKey().isEmpty()) {
            node.remove(API_KEY);
        } else {
            node.put(API_KEY, config.apiKey());
        }
        node.put(MODEL, config.model().id());
        node.putBoolean(TIPS, config.tips());
    }
}
