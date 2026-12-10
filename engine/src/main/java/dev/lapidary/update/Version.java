package dev.lapidary.update;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A release version such as 1.2.0, compared number by number: 1.10 comes after 1.9, and 1.2 is
 * the same release as 1.2.0. That makes the natural order inconsistent with {@code equals}, which
 * compares the numbers as written.
 *
 * @param numbers the numbers between the dots, most significant first
 */
public record Version(List<Integer> numbers) implements Comparable<Version> {

    /** A release tag or version: up to four numbers, optionally after a "v". */
    private static final Pattern FORM = Pattern.compile("v?(\\d{1,9}(?:\\.\\d{1,9}){0,3})");

    public Version {
        numbers = List.copyOf(numbers);
        if (numbers.isEmpty() || numbers.stream().anyMatch(number -> number < 0)) {
            throw new IllegalArgumentException("Not a version: " + numbers);
        }
    }

    /**
     * Reads a version such as {@code 1.2.0}, or a tag such as {@code v1.2.0}. Anything else, such
     * as a pre-release {@code 1.3.0-rc1}, is not a release version.
     */
    public static Optional<Version> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher matcher = FORM.matcher(text.strip());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        return Optional.of(new Version(Arrays.stream(matcher.group(1).split("\\.")).map(Integer::valueOf).toList()));
    }

    public boolean isNewerThan(Version other) {
        return compareTo(other) > 0;
    }

    @Override
    public int compareTo(Version other) {
        int length = Math.max(numbers.size(), other.numbers.size());
        for (int i = 0; i < length; i++) {
            int order = Integer.compare(number(i), other.number(i));
            if (order != 0) {
                return order;
            }
        }
        return 0;
    }

    /** The number at a position; missing trailing numbers count as zero. */
    private int number(int index) {
        return index < numbers.size() ? numbers.get(index) : 0;
    }

    @Override
    public String toString() {
        return numbers.stream().map(String::valueOf).collect(Collectors.joining("."));
    }
}
