package dev.lapidary.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenSetTest {

    @Test
    void arithmetic() {
        TokenSet a = TokenSet.of(1, 2, 0, 0, 3, 1);
        TokenSet b = TokenSet.of(1, 1, 1, 0, 0, 0);
        assertEquals(TokenSet.of(2, 3, 1, 0, 3, 1), a.plus(b));
        assertEquals(TokenSet.of(0, 1, -1, 0, 3, 1), a.minus(b));
        assertFalse(a.minus(b).isNonNegative());
        assertEquals(TokenSet.of(0, 1, 0, 0, 3, 1), a.shortfallAfter(b));
        assertEquals(7, a.total());
        assertEquals(6, a.colorTotal());
        assertEquals(4, a.distinctKinds());
        assertEquals(3, a.max());
    }

    @Test
    void covers() {
        TokenSet a = TokenSet.of(2, 2, 0, 0, 0);
        assertTrue(a.covers(TokenSet.of(1, 2)));
        assertFalse(a.covers(TokenSet.of(0, 0, 1)));
        assertTrue(a.covers(TokenSet.EMPTY));
    }

    @Test
    void immutable() {
        TokenSet a = TokenSet.of(Gem.RED, 2);
        a.plus(Gem.RED, 5);
        a.with(Gem.BLUE, 3);
        assertEquals(TokenSet.of(Gem.RED, 2), a);
    }

    @Test
    void encodeRoundTrip() {
        TokenSet a = TokenSet.of(1, 0, 4, 0, 2, 5);
        assertEquals("1,0,4,0,2,5", a.encode());
        assertEquals(a, TokenSet.decode(a.encode()));
        assertThrows(IllegalArgumentException.class, () -> TokenSet.decode("1,2,3"));
        assertThrows(IllegalArgumentException.class, () -> TokenSet.decode("a,0,0,0,0,0"));
    }

    @Test
    void ofEachCountsOccurrences() {
        assertEquals(TokenSet.of(0, 2, 1), TokenSet.ofEach(List.of(Gem.BLUE, Gem.GREEN, Gem.BLUE)));
    }

    @Test
    void describeIsReadable() {
        assertEquals("2 Ruby, 1 Gold", TokenSet.of(0, 0, 0, 2, 0, 1).describe());
        assertEquals("nothing", TokenSet.EMPTY.describe());
        assertNotEquals(TokenSet.EMPTY, TokenSet.of(Gem.GOLD, 1));
    }
}
