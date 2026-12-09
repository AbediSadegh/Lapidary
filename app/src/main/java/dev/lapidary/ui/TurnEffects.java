package dev.lapidary.ui;

import dev.lapidary.core.Action;
import dev.lapidary.core.Action.BuyCard;
import dev.lapidary.core.Action.Pass;
import dev.lapidary.core.Action.ReserveCard;
import dev.lapidary.core.Action.ReserveFromDeck;
import dev.lapidary.core.Action.TakeGems;
import dev.lapidary.core.Card;
import dev.lapidary.core.CardLibrary;
import dev.lapidary.core.GameState;
import dev.lapidary.core.Gem;
import dev.lapidary.core.Patron;
import dev.lapidary.core.PlayerState;
import dev.lapidary.core.Rules;
import dev.lapidary.core.TokenSet;
import dev.lapidary.core.Turn;

import java.util.ArrayList;
import java.util.List;

/**
 * Works out which pieces moved during a turn, as a list of transfers from one place on the table
 * to another. Pure logic with no JavaFX, so the animation plan can be unit tested.
 */
final class TurnEffects {

    /** What kind of piece moves. */
    enum Piece { TOKEN, CARD, CARD_BACK, PATRON }

    /** A place on the table a piece can move from or to. */
    sealed interface Place {
        record Bank(Gem gem) implements Place {
        }

        record Tokens(int seat, Gem gem) implements Place {
        }

        record Bonus(int seat, Gem gem) implements Place {
        }

        /** A card in a player's reserve, at the index it has in that player's hand. */
        record Reserved(int seat, int index) implements Place {
        }

        record Display(int cardId) implements Place {
        }

        record Deck(int tier, boolean orient) implements Place {
        }

        record PatronTile(int patronId) implements Place {
        }

        record Patrons(int seat) implements Place {
        }
    }

    /**
     * One moving piece. {@code gem} is set for tokens and {@code id} is the card or patron id
     * (or 0 for a card back).
     */
    record Transfer(Piece piece, Place from, Place to, Gem gem, int id) {
    }

    private TurnEffects() {
    }

    static List<Transfer> of(GameState before, Turn turn, GameState after) {
        int seat = before.currentPlayer();
        List<Transfer> moves = new ArrayList<>();
        boolean changesCards = turn.action() instanceof ReserveFromDeck || turn.action() instanceof BuyCard
                || turn.conquest() != null;
        GameState acted = changesCards ? Rules.afterAction(before, turn.action()) : before;
        switch (turn.action()) {
            case TakeGems(TokenSet gems, Gem extra) -> {
                TokenSet taken = extra == null ? gems : gems.plus(extra, 1);
                tokens(moves, taken, g -> new Place.Bank(g), g -> new Place.Tokens(seat, g));
            }
            case ReserveCard(int id) -> {
                moves.add(new Transfer(Piece.CARD, new Place.Display(id), reservedPlace(after, seat, id), null, id));
                goldFromReserve(moves, before, seat);
            }
            case ReserveFromDeck(int tier, boolean orient, int keep) -> {
                int id = acted.player(seat).reserved().getLast().card().id();
                moves.add(new Transfer(Piece.CARD_BACK, new Place.Deck(tier, orient), reservedPlace(acted, seat, id), null, id));
                goldFromReserve(moves, before, seat);
            }
            case BuyCard buy -> purchase(moves, before, acted, seat, buy);
            case Pass() -> {
                // nothing moves
            }
        }
        if (turn.conquest() != null) {
            purchase(moves, acted, Rules.afterConquest(acted, turn.conquest()), seat, turn.conquest());
        }
        tokens(moves, turn.discards(), g -> new Place.Tokens(seat, g), g -> new Place.Bank(g));
        List<Patron> had = before.player(seat).patrons();
        for (Patron patron : after.player(seat).patrons()) {
            if (!had.contains(patron)) {
                moves.add(new Transfer(Piece.PATRON, new Place.PatronTile(patron.id()), new Place.Patrons(seat), null, patron.id()));
            }
        }
        return List.copyOf(moves);
    }

    /** The tokens paid, the card bought, the cards it takes for free and the Counting House gem. */
    private static void purchase(List<Transfer> moves, GameState before, GameState after, int seat, BuyCard buy) {
        PlayerState buyer = before.player(seat);
        Card card = CardLibrary.card(buy.cardId()).orElseThrow();
        TokenSet paid = Rules.payment(buyer, card, Rules.VIRTUAL_GOLD * buy.purchase().goldCards().size())
                .orElse(TokenSet.EMPTY);
        tokens(moves, paid, g -> new Place.Tokens(seat, g), g -> new Place.Bank(g));
        Place from = before.displayedCard(card.id()).isPresent() ? new Place.Display(card.id()) : reservedPlace(before, seat, card.id());
        PlayerState owner = after.player(seat);
        moves.add(new Transfer(Piece.CARD, from, bonusPlace(owner, seat, card), null, card.id()));
        for (Action.FreeTake take = buy.purchase().free(); take != null; take = take.next()) {
            Card free = CardLibrary.card(take.cardId()).orElseThrow();
            moves.add(new Transfer(Piece.CARD, new Place.Display(free.id()), bonusPlace(owner, seat, free), null, free.id()));
        }
        Gem gem = buy.purchase().postGem();
        if (gem != null) {
            moves.add(new Transfer(Piece.TOKEN, new Place.Bank(gem), new Place.Tokens(seat, gem), gem, 0));
        }
    }

    /** Where a bought card goes: the column of its colour, or the gold column for Orient gold. */
    private static Place bonusPlace(PlayerState owner, int seat, Card card) {
        Gem color = owner.colorOf(card);
        return new Place.Bonus(seat, color == null ? Gem.GOLD : color);
    }

    private static Place reservedPlace(GameState state, int seat, int cardId) {
        var hand = state.player(seat).reserved();
        for (int i = 0; i < hand.size(); i++) {
            if (hand.get(i).card().id() == cardId) {
                return new Place.Reserved(seat, i);
            }
        }
        throw new IllegalArgumentException("Card " + cardId + " is not reserved by seat " + seat);
    }

    private static void goldFromReserve(List<Transfer> moves, GameState before, int seat) {
        // The bank pays a gold whenever it has one, even if the player returns it again this turn.
        if (before.bank().get(Gem.GOLD) > 0) {
            moves.add(new Transfer(Piece.TOKEN, new Place.Bank(Gem.GOLD), new Place.Tokens(seat, Gem.GOLD), Gem.GOLD, 0));
        }
    }

    private interface PlaceOf {
        Place at(Gem gem);
    }

    private static void tokens(List<Transfer> moves, TokenSet tokens, PlaceOf from, PlaceOf to) {
        for (Gem gem : Gem.values()) {
            for (int i = 0; i < tokens.get(gem); i++) {
                moves.add(new Transfer(Piece.TOKEN, from.at(gem), to.at(gem), gem, 0));
            }
        }
    }
}
