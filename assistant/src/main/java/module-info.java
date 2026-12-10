/**
 * The game's Claude roles, on the official Anthropic SDK: a coach for one person playing the
 * computer, an analyst for friends sharing a screen, and a commentator for online games.
 */
module dev.lapidary.assistant {
    requires transitive dev.lapidary.engine;
    requires com.anthropic;
    requires java.logging;

    exports dev.lapidary.assistant;
}
