package dev.lapidary.ui;

import dev.lapidary.core.Expansion;
import dev.lapidary.core.Rules;
import dev.lapidary.session.GameMode;
import javafx.geometry.Insets;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.stage.Window;

/** Shows the complete rules. */
final class RulesDialog {

    private static final String RULES = """
            GOAL
            Be the wealthiest gem merchant. Prestige points come from development cards and from patrons. \
            When a player reaches %d points, the round is played to the end so that everyone has had the \
            same number of turns. The player with the most points wins; a tie goes to the player who bought \
            the fewest development cards. If that is still tied, the victory is shared.

            SETUP
            Gem tokens of each of the five colours: 4 with two players, 5 with three, 7 with four. There \
            are always 5 Gold (wild) tokens. Four cards of each tier are laid out face up; there are one more \
            patrons than players.

            ON YOUR TURN, DO EXACTLY ONE OF THESE
            • Take 3 gem tokens of different colours. (Only if fewer than 3 colours are left may you take fewer.)
            • Take 2 gem tokens of the same colour, if that pile holds at least %d tokens before you take.
            • Reserve a card: take a face-up card, or the top card of any deck face down, into your hand and \
              gain 1 Gold if any remain. You may hold at most %d reserved cards. Reserved cards cannot be \
              discarded; only you can buy them.
            • Buy a card from the display or from your own reserve. Pay its cost with tokens; Gold stands in \
              for any colour. Tokens you pay go back to the bank. An empty display slot is refilled from its deck.

            BONUSES
            Every card you own gives a permanent discount of one gem of its colour on all future purchases. \
            With enough cards, you can buy cards for free.

            TOKEN LIMIT
            At the end of your turn you may hold at most %d tokens (Gold included). Return any excess; you \
            choose which, including ones you just took.

            PATRONS
            At the end of your turn, if your card bonuses meet a patron's requirement, the patron visits you \
            automatically and is worth its points. You cannot refuse a visit. If several qualify, you choose \
            one; only one patron can visit per turn.

            IF YOU CANNOT ACT
            If no action is possible, you pass.

            CONTROLS
            Click gems in the bank to select them (click a selected gem again to take two of it), then press \
            “Take gems”. Click a card to buy or reserve it; double-click to buy at once. Click a deck to reserve \
            its top card. Click one of your reserved cards to buy it. Cards outlined in green are affordable.
            """.formatted(Rules.WINNING_POINTS, Rules.TAKE_TWO_MINIMUM, Rules.MAX_RESERVED, Rules.MAX_TOKENS);

    private static final String CITIES = """
            THE CITIES (Silk Road)
            Three city tiles replace the patrons; there are no patrons in this game.

            Each city shows a number of prestige points and the card bonuses needed, like a patron. A \
            number followed by “=” means that many cards of one colour that is not otherwise named on the \
            tile.

            END OF THE GAME
            At the end of your turn, check whether you have at least the city's prestige points and its \
            cards. As soon as a player fulfils any city, the round is finished so that everyone has had the \
            same number of turns; reaching %d prestige alone no longer ends the game.

            WINNER
            Only players who fulfil a city at the end of the round can win. If one does, they win. If \
            several do, the one with the most prestige wins; a tie goes to the fewest cards, and if that is \
            still tied the victory is shared. Markers on each city show who fulfils it now.
            """.formatted(Rules.WINNING_POINTS);

    private static final String TRADING_POSTS = """
            THE TRADING POSTS (Silk Road)
            Five trading posts sit above the cards. At the end of your turn, after the patrons, you may \
            open one trading post whose card requirement you meet. Its power lasts until the end of the \
            game. Every player can open every post, but each player opens at most one per turn.

            COUNTING HOUSE (1 white, 3 red): after each purchase, take 1 gem of any colour (not gold), \
            even one you just spent.
            SCOUTS (3 black): when you reserve from a deck, draw 2 cards, keep one and put the other at \
            the bottom of its deck.
            MARKET (2 white): after taking 2 gems of the same colour, also take 1 gem of another colour.
            MINT (3 blue, 1 black): every gold you spend pays for 2 gems of the same colour.
            EMBASSY (5 green): 1 prestige point for each trading post you own, this one included.

            Click a trading post's tile to see its full text. Your posts are marked on your panel.
            """;

    private static final String ORIENT = """
            THE ORIENT (Sun Never Sets)
            Each tier has a second, smaller row: 2 face-up Orient cards beside the base cards, with their \
            own deck. Orient cards are bought and reserved like any other card and fill the same hand.

            ORIENT CARDS
            • Gold card (no colour): when you buy another card, you may discard it to pay like 2 gold for \
            that card only; any unused part is lost. Its prestige counts while you keep it.
            • Copy card: takes the colour of a card you already own; you need one with a bonus to buy it.
            • Copy-and-take card: copies a colour, then take any face-up tier I card for free.
            • Double card: gives 2 bonuses of its colour, though it is still one card.
            • Take card: then take any face-up tier II card for free.
            • Sacrifice card: instead of tokens, pay by discarding 2 of your cards of the shown colour; \
            copied cards of that colour must go first.
            A card taken for free resolves its own effect too. A card you take for free is refilled like \
            any purchase.
            """;

    private static final String STRONGHOLDS = """
            THE STRONGHOLDS (Sun Never Sets)
            Each player has 3 strongholds in their colour.

            AFTER EVERY PURCHASE you must do one of these, before the bought card is replaced:
            • place one of your strongholds from your supply, or move one already on the table, onto a \
            face-up card that carries no opponent's stronghold (it may carry your own); or
            • remove a card's only opposing stronghold and give it back to its owner.

            OCCUPATION
            A card with strongholds on it can only be bought or reserved by the player who owns them. When \
            you buy or reserve a card with your own strongholds, they come back to you.

            CONQUEST
            When all 3 of your strongholds stand on one card, you may buy it right after your action by \
            paying its usual cost, with anything gained this turn. Your strongholds come back to you. This \
            happens before returning tokens and before patrons or cities.
            """;

    private static final String DUEL = """
            GOAL
            You win at the end of your turn as soon as you have 20 prestige points, or 10 crowns, or 10 \
            prestige points on cards of a single colour.

            SETUP
            The bag holds 4 tokens of each gem colour, 2 pearls and 3 gold. They are laid on the 5×5 \
            board in a spiral from the middle. The pyramid shows 5 level I, 4 level II and 3 level III \
            cards; 4 royal cards wait above the board. 3 privileges lie on the table, and the player who \
            does not start takes one.

            OPTIONAL ACTIONS (before the main action, in this order)
            • Use privileges: return any number of your privileges to the table and take 1 token (not \
            gold) from anywhere on the board for each.
            • Refill the board: put every token from the bag on the empty places. Your opponent takes a \
            privilege.

            MAIN ACTION (exactly one)
            • Take up to 3 tokens next to each other in one line: a row, a column or a diagonal, with no \
            gaps and no gold. Taking 3 of the same colour, or both pearls, gives your opponent a privilege.
            • Take 1 gold token and reserve a card from the pyramid or the top of a deck. You hold at \
            most 3 reserved cards.
            • Buy a card from the pyramid or your reserve. Your bonuses lower its cost; gold stands in for \
            any gem or pearl. Spent tokens go back to the bag.
            If no main action is possible you must refill the board first; if the bag is empty too, you pass.

            PRIVILEGES
            Whenever you gain a privilege, take it from the table; when none are left there, take one from \
            your opponent.

            CARD ABILITIES (when you buy the card)
            ↻ Play again: take another turn after this one.
            + Token: take 1 token of the card's colour from the board.
            Scroll: take a privilege.
            ✋ Take 1 token (not gold) from your opponent.
            Colour wheel: the card copies the colour of a bonus you own; you need one to buy it.

            ROYALS
            When you reach 3 crowns, and again at 6, choose one of the royal cards. Some give a privilege, \
            another turn or a token from your opponent; all give prestige.

            END OF TURN
            You may hold 10 tokens; return the excess to the bag. Then check the three victory conditions.

            CONTROLS
            Click tokens on the board to choose a line, then “Take”. Click a gold token, then a card or a \
            deck, to reserve. Click a card to buy or reserve it; double-click to buy at once. Your reserved \
            cards are on your panel: click one to buy it. Cards outlined in green are affordable.
            """;

    private static final String COUNTERFEITERS = """
            THE COUNTERFEITERS
            Four glassware tokens join the bag. Glassware is a token like any other: privileges and lines \
            may take it, it counts toward the 10-token limit, and gold may stand in for it.

            THE MARKET
            Three counterfeiter cards are face up beside their deck. Buying one is a fourth main action; \
            each costs tokens, always including glassware. A bought counterfeiter is replaced from the deck.

            POWERS
            Each counterfeiter's power may be used once per turn.
            • Discounts: when you buy a card, spend glassware to lower its cost: 2 of the shown colour per \
            glassware (up to twice), 1 of any colour per glassware (up to twice), 3 of one colour for 2 \
            glassware, or 1 pearl for 1 glassware.
            • Forged Charter: your first privilege each turn takes 2 tokens instead of 1.
            • Glass Hoarder: your glassware does not count toward the token limit.
            • False Crown: 2 crowns at once.
            • Fence: you may hold 5 reserved cards, and reserve 2 cards with one gold.
            • Gem Swapper: a card's “take a matching token” gives you 2 of them, or 1 token of any kind.
            • End of turn, after your main action: the Hourglass Smith (1 glassware and a privilege) \
            gives another turn; the Pickpocket (1 glassware and a privilege) takes a token from your \
            opponent; the Court Briber (1 glassware plus 1 per royal you own) takes a royal; the Archivist \
            (2 glassware) looks at the top 3 cards of a deck and reserves one, the others go under the deck.

            COUNTERFEIT ROYALS
            The royals are shuffled with counterfeit royals, and 4 of them are shown. A royal taken is \
            replaced. Counterfeit royals may: let you win with 9 crowns or 9 points in one colour, reserve \
            a card without gold, take a gold token, take a counterfeiter, take up to 4 tokens of one kind \
            or up to 3 of any kinds from the board, or draw 2 tokens from the bag.
            """;

    private RulesDialog() {
    }

    /** The rules of every game, starting with the classic game. */
    static void show(Window owner) {
        show(owner, GameMode.CLASSIC);
    }

    /** The rules, opened on the page of the given game. */
    static void show(Window owner, GameMode mode) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("How to play");
        dialog.setHeaderText(mode.describe() + " — rules");
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        Tab classic = tab("Classic", RULES);
        tabs.getTabs().add(classic);
        for (Expansion module : Expansion.values()) {
            Tab t = tab(module.displayName(), switch (module) {
                case CITIES -> CITIES;
                case TRADING_POSTS -> TRADING_POSTS;
                case ORIENT -> ORIENT;
                case STRONGHOLDS -> STRONGHOLDS;
            });
            tabs.getTabs().add(t);
            if (mode.expansions().contains(module) && tabs.getSelectionModel().getSelectedItem() == classic
                    && mode.expansions().size() == 1) {
                tabs.getSelectionModel().select(t);
            }
        }
        Tab duel = tab("Duel", DUEL);
        Tab counterfeiters = tab("Counterfeiters", COUNTERFEITERS);
        tabs.getTabs().addAll(duel, counterfeiters);
        if (mode.family() == GameMode.Family.DUEL) {
            tabs.getSelectionModel().select(duel);
        }
        tabs.setPrefSize(700, 560);
        dialog.getDialogPane().setContent(tabs);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().getStyleClass().add("lapidary-dialog");
        dialog.show();
    }

    private static Tab tab(String title, String rules) {
        Text text = new Text(rules);
        text.getStyleClass().add("rules-text");
        TextFlow flow = new TextFlow(text);
        flow.setPrefWidth(640);
        flow.setPadding(new Insets(8, 12, 8, 4));
        ScrollPane scroll = new ScrollPane(flow);
        scroll.setFitToWidth(true);
        return new Tab(title, scroll);
    }
}
