package dev.lapidary.core;

/** The stronghold decision that follows every purchase in the Strongholds module. */
public sealed interface StrongholdMove {

    /** Place a stronghold from the player's supply onto a face-up card. */
    record Place(int cardId) implements StrongholdMove {
    }

    /** Move one of the player's strongholds from one face-up card to another. */
    record Move(int fromCardId, int toCardId) implements StrongholdMove {
    }

    /** Send back the single opponent stronghold standing on a card. */
    record Remove(int cardId) implements StrongholdMove {
    }
}
