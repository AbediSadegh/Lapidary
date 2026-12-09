package dev.lapidary.core;

import java.util.Arrays;
import java.util.StringJoiner;

/**
 * An immutable multiset of gem counts, indexed by {@link Gem}. Used for banks, hands, costs,
 * bonuses and patron requirements. Counts may be negative only as an intermediate result of
 * {@link #minus(TokenSet)}; use {@link #isNonNegative()} to check.
 */
public final class TokenSet {

    public static final TokenSet EMPTY = new TokenSet(new int[Gem.values().length]);

    private final int[] counts;

    private TokenSet(int[] counts) {
        this.counts = counts;
    }

    public static TokenSet of(Gem gem, int count) {
        return EMPTY.with(gem, count);
    }

    /** Counts in {@link Gem} order: white, blue, green, red, black and optionally gold. */
    public static TokenSet of(int... values) {
        if (values.length > Gem.values().length) {
            throw new IllegalArgumentException("Too many counts: " + values.length);
        }
        return new TokenSet(Arrays.copyOf(values, Gem.values().length));
    }

    public static TokenSet ofEach(Iterable<Gem> gems) {
        int[] c = new int[Gem.values().length];
        for (Gem gem : gems) {
            c[gem.ordinal()]++;
        }
        return new TokenSet(c);
    }

    public int get(Gem gem) {
        return counts[gem.ordinal()];
    }

    public TokenSet with(Gem gem, int count) {
        int[] c = counts.clone();
        c[gem.ordinal()] = count;
        return new TokenSet(c);
    }

    public TokenSet plus(Gem gem, int count) {
        return with(gem, get(gem) + count);
    }

    public TokenSet plus(TokenSet other) {
        int[] c = counts.clone();
        for (int i = 0; i < c.length; i++) {
            c[i] += other.counts[i];
        }
        return new TokenSet(c);
    }

    public TokenSet minus(TokenSet other) {
        int[] c = counts.clone();
        for (int i = 0; i < c.length; i++) {
            c[i] -= other.counts[i];
        }
        return new TokenSet(c);
    }

    /** Component-wise {@code max(0, this - other)}. */
    public TokenSet shortfallAfter(TokenSet other) {
        int[] c = new int[counts.length];
        for (int i = 0; i < c.length; i++) {
            c[i] = Math.max(0, counts[i] - other.counts[i]);
        }
        return new TokenSet(c);
    }

    public int total() {
        return Arrays.stream(counts).sum();
    }

    /** Total of the five coloured gems, ignoring gold. */
    public int colorTotal() {
        return total() - get(Gem.GOLD);
    }

    /** Number of distinct gem kinds with a positive count. */
    public int distinctKinds() {
        return (int) Arrays.stream(counts).filter(n -> n > 0).count();
    }

    public int max() {
        return Arrays.stream(counts).max().orElse(0);
    }

    public boolean isEmpty() {
        return Arrays.stream(counts).allMatch(n -> n == 0);
    }

    public boolean isNonNegative() {
        return Arrays.stream(counts).allMatch(n -> n >= 0);
    }

    /** True when every count here is at least the corresponding count in {@code other}. */
    public boolean covers(TokenSet other) {
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] < other.counts[i]) {
                return false;
            }
        }
        return true;
    }

    /** Compact protocol form: six comma separated counts, e.g. {@code 1,0,2,0,0,1}. */
    public String encode() {
        StringJoiner joiner = new StringJoiner(",");
        for (int n : counts) {
            joiner.add(Integer.toString(n));
        }
        return joiner.toString();
    }

    public static TokenSet decode(String text) {
        String[] parts = text.split(",", -1);
        if (parts.length != Gem.values().length) {
            throw new IllegalArgumentException("Expected " + Gem.values().length + " counts: " + text);
        }
        int[] c = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            c[i] = Integer.parseInt(parts[i].trim());
        }
        return new TokenSet(c);
    }

    /** Human readable form such as {@code 2 Ruby, 1 Onyx}. */
    public String describe() {
        StringJoiner joiner = new StringJoiner(", ");
        for (Gem gem : Gem.values()) {
            if (get(gem) != 0) {
                joiner.add(get(gem) + " " + gem.displayName());
            }
        }
        return joiner.length() == 0 ? "nothing" : joiner.toString();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TokenSet other && Arrays.equals(counts, other.counts);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(counts);
    }

    @Override
    public String toString() {
        return "TokenSet[" + encode() + "]";
    }
}
