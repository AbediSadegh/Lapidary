package dev.lapidary.core;

import dev.lapidary.core.Action.BuyCard;
import dev.lapidary.core.Action.FreeTake;
import dev.lapidary.core.Action.Pass;
import dev.lapidary.core.Action.Purchase;
import dev.lapidary.core.Action.ReserveCard;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.Action.TakeGems;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The rules of the game and its expansion modules. All methods are pure: they never modify the
 * states they are given.
 *
 * <p>A turn resolves in these steps: the action ({@link #afterAction}), an optional conquest
 * ({@link #afterConquest}), returning tokens above the hand limit, a patron visit and a trading
 * post. Then play passes on and the end of the game is checked.
 */
public final class Rules {

    public static final int WINNING_POINTS = 15;
    public static final int MAX_TOKENS = 10;
    public static final int MAX_RESERVED = 3;
    public static final int MAX_DIFFERENT_GEMS = 3;
    /** A pile must hold at least this many tokens before a player may take two from it. */
    public static final int TAKE_TWO_MINIMUM = 4;
    /** Strongholds per player (Strongholds module). */
    public static final int STRONGHOLDS = 3;
    /** Virtual gold granted by discarding an Orient gold card. */
    public static final int VIRTUAL_GOLD = 2;
    /** Cards discarded to buy a sacrifice card. */
    public static final int SACRIFICED_CARDS = 2;

    private Rules() {
    }

    // ---------------------------------------------------------------- queries

    /**
     * Every legal action for the current player; {@link Pass} only when nothing else is legal.
     * Purchases are listed without the decisions their effects need (see {@link Purchases}), and
     * takes without the Market's extra gem.
     */
    public static List<Action> legalActions(GameState state) {
        if (state.isGameOver()) {
            return List.of();
        }
        List<Action> actions = new ArrayList<>();
        addTakeActions(state, actions);
        int seat = state.currentPlayer();
        PlayerState player = state.current();
        if (player.reserved().size() < MAX_RESERVED) {
            for (int tier = 1; tier <= GameState.TIERS; tier++) {
                for (Card card : state.faceUp(tier)) {
                    if (!isBlocked(state, seat, card.id())) {
                        actions.add(new ReserveCard(card.id()));
                    }
                }
                if (!state.deck(tier).isEmpty()) {
                    actions.add(new ReserveFromDeck(tier));
                }
                if (!state.orientDeck(tier).isEmpty()) {
                    actions.add(new ReserveFromDeck(tier, true, 0));
                }
            }
        }
        for (int tier = 1; tier <= GameState.TIERS; tier++) {
            for (Card card : state.faceUp(tier)) {
                if (!isBlocked(state, seat, card.id()) && canAfford(player, card)) {
                    actions.add(new BuyCard(card.id()));
                }
            }
        }
        for (Reservation r : player.reserved()) {
            if (canAfford(player, r.card())) {
                actions.add(new BuyCard(r.card().id()));
            }
        }
        if (actions.isEmpty()) {
            actions.add(new Pass());
        }
        return List.copyOf(actions);
    }

    private static void addTakeActions(GameState state, List<Action> actions) {
        TokenSet bank = state.bank();
        List<Gem> available = Gem.COLORS.stream().filter(g -> bank.get(g) > 0).toList();
        int size = Math.min(MAX_DIFFERENT_GEMS, available.size());
        if (size > 0) {
            combinations(available, size, 0, new ArrayList<>(), actions);
        }
        for (Gem gem : Gem.COLORS) {
            if (bank.get(gem) >= TAKE_TWO_MINIMUM) {
                actions.add(new TakeGems(TokenSet.of(gem, 2)));
            }
        }
    }

    private static void combinations(List<Gem> gems, int size, int start, List<Gem> chosen, List<Action> out) {
        if (chosen.size() == size) {
            out.add(new TakeGems(TokenSet.ofEach(chosen)));
            return;
        }
        for (int i = start; i < gems.size(); i++) {
            chosen.add(gems.get(i));
            combinations(gems, size, i + 1, chosen, out);
            chosen.removeLast();
        }
    }

    /** Whether another player's strongholds stand on a face-up card, so the seat may not take it. */
    public static boolean isBlocked(GameState state, int seat, int cardId) {
        return state.garrison(cardId).map(g -> g.seat() != seat).orElse(false);
    }

    /**
     * Whether a player can buy a card at all, discarding every Orient gold card they own if
     * need be.
     */
    public static boolean canAfford(PlayerState player, Card card) {
        if (card.kind() == CardKind.SACRIFICE) {
            return player.cardsOf(card.sacrificeColor()).size() >= SACRIFICED_CARDS;
        }
        if (card.kind().needsAssociation() && player.bonuses().total() == 0) {
            return false;
        }
        int goldCards = goldCards(player, card).size();
        return payment(player, card, VIRTUAL_GOLD * goldCards).isPresent();
    }

    /** The player's Orient gold cards that could pay for {@code card}. */
    public static List<Card> goldCards(PlayerState player, Card card) {
        return player.purchased().stream()
                .filter(c -> c.kind() == CardKind.DOUBLE_GOLD && c.id() != card.id())
                .toList();
    }

    /**
     * The tokens a player spends to buy a card without Orient gold: bonuses first, then matching
     * gems, and gold only for what is still missing. Empty if the player cannot afford it.
     */
    public static Optional<TokenSet> payment(PlayerState player, Card card) {
        return payment(player, card, 0);
    }

    /**
     * The tokens a player spends to buy a card when {@code virtualGold} pieces of Orient gold
     * are available: bonuses first, then matching gems, then virtual gold and finally real gold.
     * With the Mint each gold piece pays for two gems of one colour.
     */
    public static Optional<TokenSet> payment(PlayerState player, Card card, int virtualGold) {
        if (card.kind() == CardKind.SACRIFICE) {
            return Optional.of(TokenSet.EMPTY);
        }
        TokenSet owed = card.cost().shortfallAfter(player.bonuses());
        TokenSet tokens = player.tokens();
        TokenSet pay = TokenSet.EMPTY;
        for (Gem gem : Gem.COLORS) {
            pay = pay.with(gem, Math.min(owed.get(gem), tokens.get(gem)));
        }
        int realGold = Math.max(0, goldPieces(player, card) - virtualGold);
        if (realGold > tokens.get(Gem.GOLD)) {
            return Optional.empty();
        }
        return Optional.of(pay.with(Gem.GOLD, realGold));
    }

    /** Gold pieces (real or virtual) a purchase needs after bonuses and matching gems. */
    public static int goldPieces(PlayerState player, Card card) {
        if (card.kind() == CardKind.SACRIFICE) {
            return 0;
        }
        TokenSet owed = card.cost().shortfallAfter(player.bonuses());
        boolean mint = player.has(TradingPost.MINT);
        int pieces = 0;
        for (Gem gem : Gem.COLORS) {
            int missing = Math.max(0, owed.get(gem) - player.tokens().get(gem));
            pieces += mint ? (missing + 1) / 2 : missing;
        }
        return pieces;
    }

    /** Patrons on the table whose requirements the current player's bonuses meet. */
    public static List<Patron> eligiblePatrons(GameState state) {
        TokenSet bonuses = state.current().bonuses();
        return state.patrons().stream().filter(p -> p.isSatisfiedBy(bonuses)).toList();
    }

    /** Trading posts the current player lacks and qualifies for (Trading Posts module). */
    public static List<TradingPost> eligiblePosts(GameState state) {
        if (!state.uses(Expansion.TRADING_POSTS)) {
            return List.of();
        }
        PlayerState player = state.current();
        TokenSet bonuses = player.bonuses();
        return List.of(TradingPost.values()).stream()
                .filter(p -> !player.has(p) && bonuses.covers(p.requirement()))
                .toList();
    }

    /** Tokens the current player must return to get down to the hand limit. */
    public static int excessTokens(GameState state) {
        return Math.max(0, state.current().tokens().total() - MAX_TOKENS);
    }

    /**
     * The card the current player may conquer after their action (Strongholds module): one
     * carrying all of their strongholds that they can afford.
     */
    public static Optional<Card> conquestTarget(GameState acted) {
        if (!acted.uses(Expansion.STRONGHOLDS)) {
            return Optional.empty();
        }
        int seat = acted.currentPlayer();
        for (Map.Entry<Integer, Garrison> e : acted.garrisons().entrySet()) {
            if (e.getValue().seat() == seat && e.getValue().count() == STRONGHOLDS) {
                return acted.displayedCard(e.getKey()).filter(c -> canAfford(acted.current(), c));
            }
        }
        return Optional.empty();
    }

    /**
     * The stronghold decisions open to a player after a purchase, with the cards in
     * {@code leaving} already gone from the table.
     */
    public static List<StrongholdMove> strongholdOptions(GameState state, int seat, Set<Integer> leaving) {
        if (!state.uses(Expansion.STRONGHOLDS)) {
            return List.of();
        }
        List<Integer> table = new ArrayList<>();
        for (int tier = 1; tier <= GameState.TIERS; tier++) {
            for (Card card : state.faceUp(tier)) {
                if (!leaving.contains(card.id())) {
                    table.add(card.id());
                }
            }
        }
        return strongholdOptions(table, state.garrisons(), seat);
    }

    private static List<StrongholdMove> strongholdOptions(List<Integer> table, Map<Integer, Garrison> garrisons, int seat) {
        int placed = 0;
        List<Integer> own = new ArrayList<>();
        List<Integer> targets = new ArrayList<>();
        List<StrongholdMove> options = new ArrayList<>();
        for (int id : table) {
            Garrison g = garrisons.get(id);
            if (g == null || g.seat() == seat) {
                targets.add(id);
            }
            if (g != null && g.seat() == seat) {
                placed += g.count();
                own.add(id);
            }
            if (g != null && g.seat() != seat && g.count() == 1) {
                options.add(new StrongholdMove.Remove(id));
            }
        }
        List<StrongholdMove> moves = new ArrayList<>();
        if (placed < STRONGHOLDS) {
            targets.forEach(t -> moves.add(new StrongholdMove.Place(t)));
        }
        for (int from : own) {
            for (int to : targets) {
                if (to != from) {
                    moves.add(new StrongholdMove.Move(from, to));
                }
            }
        }
        moves.addAll(options);
        return List.copyOf(moves);
    }

    /** Explains why an action is illegal, or empty if it is legal. */
    public static Optional<String> checkAction(GameState state, Action action) {
        try {
            afterAction(state, action);
            return Optional.empty();
        } catch (IllegalMoveException e) {
            return Optional.of(e.getMessage());
        }
    }

    // ---------------------------------------------------------------- resolution

    /**
     * Performs only the action part of a turn. The result still has the same current player, so
     * callers can see what follows: a possible conquest, tokens to return, qualifying patrons.
     */
    public static GameState afterAction(GameState state, Action action) {
        if (state.isGameOver()) {
            throw new IllegalMoveException("The game is over.");
        }
        GameState.Draft d = state.draft();
        switch (action) {
            case TakeGems(TokenSet gems, Gem extra) -> takeGems(d, gems, extra);
            case ReserveCard(int cardId) -> reserveCard(d, cardId);
            case ReserveFromDeck(int tier, boolean orient, int keep) -> reserveFromDeck(d, tier, orient, keep);
            case BuyCard buy -> buyCard(d, buy, false);
            case Pass() -> {
                if (!(legalActions(state).getFirst() instanceof Pass)) {
                    throw new IllegalMoveException("You may only pass when no other action is possible.");
                }
            }
        }
        return d.freeze();
    }

    /** Buys the conquered card after the action; {@code conquest} may be {@code null}. */
    public static GameState afterConquest(GameState acted, BuyCard conquest) {
        if (conquest == null) {
            return acted;
        }
        GameState.Draft d = acted.draft();
        buyCard(d, conquest, true);
        return d.freeze();
    }

    /** Resolves a whole turn and passes play to the next player. */
    public static GameState apply(GameState state, Turn turn) {
        GameState acted = afterConquest(afterAction(state, turn.action()), turn.conquest());
        GameState.Draft d = acted.draft();
        returnTokens(d, acted, turn.discards());
        receivePatron(d, turn.patronId());
        gainPost(d, turn.post());
        endTurn(d);
        return d.freeze();
    }

    private static void takeGems(GameState.Draft d, TokenSet gems, Gem extra) {
        if (!gems.isNonNegative() || gems.get(Gem.GOLD) != 0) {
            throw new IllegalMoveException("Gold can only be gained by reserving a card.");
        }
        if (gems.isEmpty()) {
            throw new IllegalMoveException("Choose gems to take.");
        }
        if (!d.bank.covers(gems)) {
            throw new IllegalMoveException("The bank does not have those gems.");
        }
        Gem pair = null;
        if (gems.max() == 2 && gems.distinctKinds() == 1) {
            pair = Gem.COLORS.stream().filter(g -> gems.get(g) == 2).findFirst().orElseThrow();
            if (d.bank.get(pair) < TAKE_TWO_MINIMUM) {
                throw new IllegalMoveException("You may take two " + pair.displayName()
                        + " only when at least " + TAKE_TWO_MINIMUM + " are in the bank.");
            }
        } else if (gems.max() == 1) {
            long available = Gem.COLORS.stream().filter(g -> d.bank.get(g) > 0).count();
            int required = (int) Math.min(MAX_DIFFERENT_GEMS, available);
            if (gems.total() != required) {
                throw new IllegalMoveException("Take " + required + " gems of different colours"
                        + (required < MAX_DIFFERENT_GEMS ? " (only " + required + " colours are left)." : "."));
            }
        } else {
            throw new IllegalMoveException("Take three different gems, or two of the same colour.");
        }
        d.bank = d.bank.minus(gems);
        TokenSet taken = gems;
        if (pair != null && d.current().has(TradingPost.MARKET)) {
            Gem first = pair;
            List<Gem> options = Gem.COLORS.stream().filter(g -> g != first && d.bank.get(g) > 0).toList();
            if (!options.isEmpty()) {
                if (extra == null || !options.contains(extra)) {
                    throw new IllegalMoveException("The Market lets you take one gem of another colour: choose it.");
                }
                d.bank = d.bank.plus(extra, -1);
                taken = taken.plus(extra, 1);
                extra = null;
            }
        }
        if (extra != null) {
            throw new IllegalMoveException("You may only take an extra gem with the Market, after taking two of one colour.");
        }
        d.setCurrent(d.current().withTokens(d.current().tokens().plus(taken)));
    }

    private static void reserveCard(GameState.Draft d, int cardId) {
        checkCanReserve(d);
        List<Slot> refills = new ArrayList<>();
        Card card = takeFromTable(d, cardId, refills)
                .orElseThrow(() -> new IllegalMoveException("That card is not on display."));
        refill(d, refills);
        finishReserve(d, new Reservation(card, false));
    }

    private static void reserveFromDeck(GameState.Draft d, int tier, boolean orient, int keep) {
        checkCanReserve(d);
        if (tier < 1 || tier > GameState.TIERS) {
            throw new IllegalMoveException("There is no tier " + tier + ".");
        }
        if (orient && !d.uses(Expansion.ORIENT)) {
            throw new IllegalMoveException("This game has no Orient cards.");
        }
        List<Card> deck = (orient ? d.orientDecks : d.decks).get(tier - 1);
        if (deck.isEmpty()) {
            throw new IllegalMoveException("The tier " + tier + " deck is empty.");
        }
        boolean scouts = d.current().has(TradingPost.SCOUTS) && deck.size() >= 2;
        if (keep < 0 || keep > (scouts ? 1 : 0)) {
            throw new IllegalMoveException(scouts
                    ? "Keep the first or the second card drawn."
                    : "You draw a single card.");
        }
        Card kept;
        if (scouts) {
            Card first = deck.removeFirst();
            Card second = deck.removeFirst();
            kept = keep == 0 ? first : second;
            deck.addLast(keep == 0 ? second : first);
        } else {
            kept = deck.removeFirst();
        }
        finishReserve(d, new Reservation(kept, true));
    }

    private static void checkCanReserve(GameState.Draft d) {
        if (d.current().reserved().size() >= MAX_RESERVED) {
            throw new IllegalMoveException("You may not hold more than " + MAX_RESERVED + " reserved cards.");
        }
    }

    private static void finishReserve(GameState.Draft d, Reservation reservation) {
        PlayerState player = d.current().withReservation(reservation);
        if (d.bank.get(Gem.GOLD) > 0) {
            d.bank = d.bank.plus(Gem.GOLD, -1);
            player = player.withTokens(player.tokens().plus(Gem.GOLD, 1));
        }
        d.setCurrent(player);
    }

    private static void buyCard(GameState.Draft d, BuyCard buy, boolean conquest) {
        int seat = d.currentPlayer;
        PlayerState player = d.current();
        Purchase p = buy.purchase();
        List<Slot> refills = new ArrayList<>();
        Card card;
        if (conquest) {
            if (!d.uses(Expansion.STRONGHOLDS)) {
                throw new IllegalMoveException("Conquest needs the Strongholds module.");
            }
            Garrison g = d.garrisons.get(buy.cardId());
            if (g == null || g.seat() != seat || g.count() != STRONGHOLDS) {
                throw new IllegalMoveException("You may only conquer a card holding all " + STRONGHOLDS
                        + " of your strongholds.");
            }
            card = takeFromTable(d, buy.cardId(), refills).orElseThrow();
        } else {
            Optional<Reservation> reserved = player.reservation(buy.cardId());
            if (reserved.isPresent()) {
                card = reserved.get().card();
            } else {
                card = takeFromTable(d, buy.cardId(), refills)
                        .orElseThrow(() -> new IllegalMoveException("That card is not on display or in your reserve."));
            }
        }

        Gem association = null;
        if (card.kind().needsAssociation()) {
            association = p.association();
            if (player.bonuses().total() == 0) {
                throw new IllegalMoveException(card.name() + " copies a bonus colour, and you own no bonus yet.");
            }
            if (association == null || !association.isColor() || player.bonuses().get(association) == 0) {
                throw new IllegalMoveException("Choose a colour you own a bonus of for " + card.name() + ".");
            }
        } else if (p.association() != null) {
            throw new IllegalMoveException(card.name() + " has a colour of its own.");
        }

        if (card.kind() == CardKind.SACRIFICE) {
            checkSacrifice(player, card, p.sacrifice());
            player = player.withoutCards(p.sacrifice());
        } else if (!p.sacrifice().isEmpty()) {
            throw new IllegalMoveException(card.name() + " is not paid by discarding cards.");
        }

        List<Integer> goldIds = p.goldCards();
        if (new HashSet<>(goldIds).size() != goldIds.size()) {
            throw new IllegalMoveException("Each Orient gold card can be discarded once.");
        }
        List<Integer> ownGold = goldCards(player, card).stream().map(Card::id).toList();
        if (!ownGold.containsAll(goldIds)) {
            throw new IllegalMoveException("You can only discard Orient gold cards you own.");
        }
        int virtual = VIRTUAL_GOLD * goldIds.size();
        PlayerState payer = player;
        TokenSet pay = payment(player, card, virtual)
                .orElseThrow(() -> new IllegalMoveException("You cannot afford " + card.name() + "."));
        if (!goldIds.isEmpty() && VIRTUAL_GOLD * (goldIds.size() - 1) >= goldPieces(payer, card)) {
            throw new IllegalMoveException("You discard more Orient gold cards than " + card.name() + " needs.");
        }
        player = player.withoutCards(goldIds);
        d.bank = d.bank.plus(pay);
        d.setCurrent(player.withTokens(player.tokens().minus(pay)).withPurchase(card, association));

        resolveFreeTake(d, card, p.free(), refills);

        if (d.current().has(TradingPost.COUNTING_HOUSE)) {
            List<Gem> options = Gem.COLORS.stream().filter(g -> d.bank.get(g) > 0).toList();
            if (!options.isEmpty()) {
                if (p.postGem() == null || !options.contains(p.postGem())) {
                    throw new IllegalMoveException("The Counting House lets you take a gem after buying: choose it.");
                }
                d.bank = d.bank.plus(p.postGem(), -1);
                d.setCurrent(d.current().withTokens(d.current().tokens().plus(p.postGem(), 1)));
            } else if (p.postGem() != null) {
                throw new IllegalMoveException("The bank has no gem left to take.");
            }
        } else if (p.postGem() != null) {
            throw new IllegalMoveException("Only the Counting House grants a gem after buying.");
        }

        placeStronghold(d, p.stronghold());
        refill(d, refills);
    }

    /** Checks the two cards discarded for a sacrifice card: copied colours must go first. */
    private static void checkSacrifice(PlayerState player, Card card, List<Integer> chosen) {
        Gem color = card.sacrificeColor();
        List<Card> ofColor = player.cardsOf(color);
        if (ofColor.size() < SACRIFICED_CARDS) {
            throw new IllegalMoveException(card.name() + " costs " + SACRIFICED_CARDS + " of your "
                    + color.displayName() + " cards.");
        }
        if (chosen.size() != SACRIFICED_CARDS || new HashSet<>(chosen).size() != SACRIFICED_CARDS) {
            throw new IllegalMoveException("Choose " + SACRIFICED_CARDS + " " + color.displayName() + " cards to discard.");
        }
        List<Integer> ids = ofColor.stream().map(Card::id).toList();
        if (!ids.containsAll(chosen)) {
            throw new IllegalMoveException("Discard " + color.displayName() + " cards you own.");
        }
        long copies = ofColor.stream().filter(c -> c.bonus() == null).count();
        long chosenCopies = ofColor.stream().filter(c -> c.bonus() == null && chosen.contains(c.id())).count();
        if (chosenCopies != Math.min(copies, SACRIFICED_CARDS)) {
            throw new IllegalMoveException("Cards that copy " + color.displayName() + " must be discarded first.");
        }
    }

    private static void resolveFreeTake(GameState.Draft d, Card source, FreeTake take, List<Slot> refills) {
        int tier = source.kind().freeTier();
        int seat = d.currentPlayer;
        List<Card> options = new ArrayList<>();
        if (tier > 0) {
            for (List<List<Card>> rows : List.of(d.display, d.orientDisplay)) {
                if (rows.size() >= tier) {
                    for (Card c : rows.get(tier - 1)) {
                        Garrison g = c == null ? null : d.garrisons.get(c.id());
                        if (c != null && (g == null || g.seat() == seat)) {
                            options.add(c);
                        }
                    }
                }
            }
        }
        if (options.isEmpty()) {
            if (take != null) {
                throw new IllegalMoveException(tier == 0
                        ? source.name() + " takes no other card."
                        : "There is no tier " + TurnDescriber.roman(tier) + " card you can take.");
            }
            return;
        }
        if (take == null) {
            throw new IllegalMoveException(source.name() + " lets you take a face-up tier "
                    + TurnDescriber.roman(tier) + " card for free: choose it.");
        }
        Card free = options.stream().filter(c -> c.id() == take.cardId()).findFirst()
                .orElseThrow(() -> new IllegalMoveException("Take a face-up tier " + TurnDescriber.roman(tier)
                        + " card that no opponent's stronghold protects."));
        takeFromTable(d, free.id(), refills);
        Gem association = null;
        if (free.kind().needsAssociation()) {
            association = take.association();
            if (association == null || !association.isColor() || d.current().bonuses().get(association) == 0) {
                throw new IllegalMoveException("Choose a colour you own a bonus of for " + free.name() + ".");
            }
        } else if (take.association() != null) {
            throw new IllegalMoveException(free.name() + " has a colour of its own.");
        }
        d.setCurrent(d.current().withPurchase(free, association));
        resolveFreeTake(d, free, take.next(), refills);
    }

    private static void placeStronghold(GameState.Draft d, StrongholdMove move) {
        int seat = d.currentPlayer;
        if (!d.uses(Expansion.STRONGHOLDS)) {
            if (move != null) {
                throw new IllegalMoveException("This game has no strongholds.");
            }
            return;
        }
        List<Integer> table = new ArrayList<>();
        for (List<List<Card>> rows : List.of(d.display, d.orientDisplay)) {
            for (List<Card> row : rows) {
                for (Card c : row) {
                    if (c != null) {
                        table.add(c.id());
                    }
                }
            }
        }
        List<StrongholdMove> options = strongholdOptions(table, d.garrisons, seat);
        if (options.isEmpty()) {
            if (move != null) {
                throw new IllegalMoveException("No stronghold can be placed now.");
            }
            return;
        }
        if (move == null || !options.contains(move)) {
            throw new IllegalMoveException("After a purchase, place or move one of your strongholds, "
                    + "or remove a lone opposing one.");
        }
        switch (move) {
            case StrongholdMove.Place(int to) -> addStronghold(d, to, seat);
            case StrongholdMove.Move(int from, int to) -> {
                Garrison g = d.garrisons.get(from);
                if (g.count() == 1) {
                    d.garrisons.remove(from);
                } else {
                    d.garrisons.put(from, new Garrison(seat, g.count() - 1));
                }
                addStronghold(d, to, seat);
            }
            case StrongholdMove.Remove(int cardId) -> d.garrisons.remove(cardId);
        }
    }

    private static void addStronghold(GameState.Draft d, int cardId, int seat) {
        Garrison g = d.garrisons.get(cardId);
        d.garrisons.put(cardId, new Garrison(seat, g == null ? 1 : g.count() + 1));
    }

    /** A display slot to refill once a purchase has been resolved. */
    private record Slot(boolean orient, int tier, int index) {
    }

    /**
     * Removes a face-up card from the table, leaving its slot empty until {@link #refill}. The
     * current player's strongholds on it return to them; another player's block the take.
     */
    private static Optional<Card> takeFromTable(GameState.Draft d, int cardId, List<Slot> refills) {
        for (boolean orient : new boolean[] {false, true}) {
            List<List<Card>> rows = orient ? d.orientDisplay : d.display;
            for (int t = 0; t < rows.size(); t++) {
                List<Card> row = rows.get(t);
                for (int i = 0; i < row.size(); i++) {
                    Card card = row.get(i);
                    if (card != null && card.id() == cardId) {
                        Garrison g = d.garrisons.get(cardId);
                        if (g != null && g.seat() != d.currentPlayer) {
                            throw new IllegalMoveException(d.players.get(g.seat()).name()
                                    + "'s strongholds protect " + card.name() + ".");
                        }
                        d.garrisons.remove(cardId);
                        row.set(i, null);
                        refills.add(new Slot(orient, t + 1, i));
                        return Optional.of(card);
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static void refill(GameState.Draft d, List<Slot> refills) {
        for (Slot slot : refills) {
            List<Card> deck = (slot.orient() ? d.orientDecks : d.decks).get(slot.tier() - 1);
            List<Card> row = (slot.orient() ? d.orientDisplay : d.display).get(slot.tier() - 1);
            row.set(slot.index(), deck.isEmpty() ? null : deck.removeFirst());
        }
    }

    private static void returnTokens(GameState.Draft d, GameState acted, TokenSet discards) {
        int excess = excessTokens(acted);
        if (!discards.isNonNegative()) {
            throw new IllegalMoveException("Returned token counts cannot be negative.");
        }
        if (discards.total() != excess) {
            throw new IllegalMoveException(excess == 0
                    ? "You may only return tokens when you hold more than " + MAX_TOKENS + "."
                    : "Return exactly " + excess + " token" + (excess == 1 ? "" : "s") + ".");
        }
        PlayerState player = d.current();
        if (!player.tokens().covers(discards)) {
            throw new IllegalMoveException("You cannot return tokens you do not hold.");
        }
        d.bank = d.bank.plus(discards);
        d.setCurrent(player.withTokens(player.tokens().minus(discards)));
    }

    private static void receivePatron(GameState.Draft d, int patronId) {
        TokenSet bonuses = d.current().bonuses();
        List<Patron> eligible = d.patrons.stream().filter(p -> p.isSatisfiedBy(bonuses)).toList();
        if (patronId == Turn.NO_PATRON) {
            if (!eligible.isEmpty()) {
                visit(d, eligible.getFirst());
            }
            return;
        }
        Patron chosen = eligible.stream().filter(p -> p.id() == patronId).findFirst()
                .orElseThrow(() -> new IllegalMoveException("That patron cannot visit you."));
        visit(d, chosen);
    }

    private static void visit(GameState.Draft d, Patron patron) {
        d.patrons.remove(patron);
        d.setCurrent(d.current().withPatron(patron));
    }

    private static void gainPost(GameState.Draft d, TradingPost post) {
        List<TradingPost> eligible = eligiblePosts(d.freeze());
        if (post == null) {
            if (!eligible.isEmpty()) {
                d.setCurrent(d.current().withPost(eligible.getFirst()));
            }
            return;
        }
        if (!eligible.contains(post)) {
            throw new IllegalMoveException("You do not qualify for the " + post.displayName() + ".");
        }
        d.setCurrent(d.current().withPost(post));
    }

    private static void endTurn(GameState.Draft d) {
        if (d.uses(Expansion.CITIES)) {
            if (d.freeze().fulfilsCity(d.currentPlayer)) {
                d.finalRound = true;
            }
        } else if (d.current().points() >= WINNING_POINTS) {
            d.finalRound = true;
        }
        d.turnsPlayed++;
        d.currentPlayer = (d.currentPlayer + 1) % d.players.size();
        // The round in which someone reaches the target is played out, so everyone gets the same
        // number of turns; the game ends when play would return to the first player.
        if (d.finalRound && d.currentPlayer == 0) {
            GameState end = d.freeze();
            boolean anyCity = false;
            for (int i = 0; i < d.players.size(); i++) {
                anyCity |= end.fulfilsCity(i);
            }
            if (d.uses(Expansion.CITIES) && !anyCity) {
                d.finalRound = false; // the city was lost again by discarding cards: play on
            } else {
                d.gameOver = true;
            }
        }
    }
}
