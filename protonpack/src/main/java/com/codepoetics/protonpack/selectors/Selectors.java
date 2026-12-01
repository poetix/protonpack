package com.codepoetics.protonpack.selectors;

import java.util.Comparator;
import java.util.Objects;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * Ready-made {@link Selector}s for {@link com.codepoetics.protonpack.StreamUtils#interleaveBy} and
 * {@link com.codepoetics.protonpack.StreamUtils#interleave}. Each is also a {@link ListSelector}.
 */
public final class Selectors {

    private Selectors() {
    }

    /**
     * Takes one item from each stream in turn, skipping streams that have run out.
     * @param <T> The type of the items.
     * @return A stateful selector; use a new one for each interleaved stream.
     */
    public static <T> Selector<T> roundRobin() {
        return new Selector<>() {
            private int startIndex;

            @Override
            public Integer apply(@Nullable T[] options) {
                Objects.requireNonNull(options, "options must not be null");
                int result = startIndex;
                while (options[result] == null) {
                    result = (result + 1) % options.length;
                }

                startIndex = (result + 1) % options.length;
                return result;
            }
        };
    }

    /**
     * Takes the smallest of the available items, in natural order.
     * @param <T> The type of the items.
     * @return A stateful selector; use a new one for each interleaved stream.
     */
    public static <T extends Comparable<? super T>> Selector<T> takeMin() {
        return takeMin(Comparator.naturalOrder());
    }

    /**
     * Takes the smallest of the available items, according to the supplied comparator. Ties are broken round-robin.
     * @param comparator The comparator used to order items.
     * @param <T> The type of the items.
     * @return A stateful selector; use a new one for each interleaved stream.
     */
    public static <T> Selector<T> takeMin(Comparator<? super T> comparator) {
        Objects.requireNonNull(comparator, "comparator must not be null");
        return new Selector<>() {
            private int startIndex;

            @Override
            public Integer apply(@Nullable T[] options) {
                Objects.requireNonNull(options, "options must not be null");
                T smallest = Stream.of(options).filter(Objects::nonNull).min(comparator).orElseThrow();

                int result = startIndex;
                while (options[result] == null || comparator.compare(smallest, options[result]) != 0) {
                    result = (result + 1) % options.length;
                }

                startIndex = (result + 1) % options.length;
                return result;
            }
        };
    }

    /**
     * Takes the largest of the available items, in natural order.
     * @param <T> The type of the items.
     * @return A stateful selector; use a new one for each interleaved stream.
     */
    public static <T extends Comparable<? super T>> Selector<T> takeMax() {
        return takeMax(Comparator.naturalOrder());
    }

    /**
     * Takes the largest of the available items, according to the supplied comparator. Ties are broken round-robin.
     * @param comparator The comparator used to order items.
     * @param <T> The type of the items.
     * @return A stateful selector; use a new one for each interleaved stream.
     */
    public static <T> Selector<T> takeMax(Comparator<? super T> comparator) {
        Objects.requireNonNull(comparator, "comparator must not be null");
        return takeMin(comparator.reversed());
    }
}
