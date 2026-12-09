package dev.lapidary.duel;

import java.util.Arrays;
import java.util.StringJoiner;

/** An immutable multiset of duel tokens. */
public final class Tokens {

    public static final Tokens EMPTY = new Tokens(new int[Token.values().length]);

    private final int[] counts;

    private Tokens(int[] counts) {
        this.counts = counts;
    }

    public static Tokens of(Token token, int count) {
        return EMPTY.with(token, count);
    }

    /** Counts in {@link Token} order; missing trailing counts are zero. */
    public static Tokens of(int... values) {
        int[] c = new int[Token.values().length];
        System.arraycopy(values, 0, c, 0, Math.min(values.length, c.length));
        return new Tokens(c);
    }

    public int get(Token token) {
        return counts[token.ordinal()];
    }

    public Tokens with(Token token, int count) {
        int[] c = counts.clone();
        c[token.ordinal()] = count;
        return new Tokens(c);
    }

    public Tokens plus(Token token, int count) {
        return with(token, get(token) + count);
    }

    public Tokens plus(Tokens other) {
        int[] c = counts.clone();
        for (int i = 0; i < c.length; i++) {
            c[i] += other.counts[i];
        }
        return new Tokens(c);
    }

    public Tokens minus(Tokens other) {
        int[] c = counts.clone();
        for (int i = 0; i < c.length; i++) {
            c[i] -= other.counts[i];
        }
        return new Tokens(c);
    }

    public int total() {
        return Arrays.stream(counts).sum();
    }

    public boolean isEmpty() {
        return Arrays.stream(counts).allMatch(n -> n == 0);
    }

    public boolean isNonNegative() {
        return Arrays.stream(counts).allMatch(n -> n >= 0);
    }

    public boolean covers(Tokens other) {
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] < other.counts[i]) {
                return false;
            }
        }
        return true;
    }

    /** Eight comma separated counts. */
    public String encode() {
        StringJoiner j = new StringJoiner(",");
        for (int n : counts) {
            j.add(Integer.toString(n));
        }
        return j.toString();
    }

    public static Tokens decode(String text) {
        String[] parts = text.split(",", -1);
        if (parts.length != Token.values().length) {
            throw new IllegalArgumentException("Expected " + Token.values().length + " counts: " + text);
        }
        int[] c = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            c[i] = Integer.parseInt(parts[i].trim());
        }
        return new Tokens(c);
    }

    public String describe() {
        StringJoiner j = new StringJoiner(", ");
        for (Token t : Token.values()) {
            if (get(t) != 0) {
                j.add(get(t) + " " + t.displayName());
            }
        }
        return j.length() == 0 ? "nothing" : j.toString();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Tokens other && Arrays.equals(counts, other.counts);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(counts);
    }

    @Override
    public String toString() {
        return "Tokens[" + encode() + "]";
    }
}
