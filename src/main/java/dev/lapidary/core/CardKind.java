package dev.lapidary.core;

/**
 * What a development card does besides granting its bonus. Base cards are {@link #STANDARD}; the
 * others are the cards of the Orient module.
 */
public enum CardKind {

    /** One bonus of the card's colour. */
    STANDARD(1, 0, false, "One bonus of its colour."),
    /** No colour. Discard it while buying a card to spend two virtual gold on that purchase. */
    DOUBLE_GOLD(1, 0, false, "No colour. Discard it while buying a card: it pays like two gold for that card only."),
    /** Takes the colour of a bonus you already own. */
    JOKER(1, 0, true, "Copies the colour of a bonus you already own. Needs a card with a bonus."),
    /** Takes the colour of a bonus you own, then takes a face-up tier I card for free. */
    JOKER_TAKE(2, 1, true, "Copies the colour of a bonus you own, then take any face-up tier I card for free."),
    /** Two bonuses of the card's colour; still one card. */
    DOUBLE_BONUS(2, 0, false, "Two bonuses of its colour, though it is still one card."),
    /** Take a face-up tier II card for free. */
    TAKE(1, 2, false, "Then take any face-up tier II card for free."),
    /** Paid by discarding two cards of the indicated colour instead of tokens. */
    SACRIFICE(1, 0, false, "Paid by discarding two of your cards of the shown colour (copied colours go first).");

    private final int bonusCount;
    private final int freeTier;
    private final boolean association;
    private final String description;

    CardKind(int bonusCount, int freeTier, boolean association, String description) {
        this.bonusCount = bonusCount;
        this.freeTier = freeTier;
        this.association = association;
        this.description = description;
    }

    /** Bonuses granted; a {@link #DOUBLE_GOLD} card grants none whatever this says. */
    public int bonusCount() {
        return this == DOUBLE_GOLD ? 0 : bonusCount;
    }

    /** The tier of the card taken for free on purchase, or 0. */
    public int freeTier() {
        return freeTier;
    }

    /** Whether the buyer must associate the card with a bonus colour they own. */
    public boolean needsAssociation() {
        return association;
    }

    /** Whether the card shows a fixed bonus colour. */
    public boolean hasFixedColor() {
        return this != DOUBLE_GOLD && !association;
    }

    public String description() {
        return description;
    }
}
