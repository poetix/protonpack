package com.codepoetics.protonpack.comparators;

import com.codepoetics.protonpack.StreamUtils;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

/**
 * Comparator utilities.
 */
public final class Comparators {

    private Comparators() {
    }

    /**
     * Creates a comparator that compares lists lexicographically: by the first pair of items that differ, compared with
     * the item comparator, or, if one list is a prefix of the other, by length (shorter first).
     * @param itemComparator The comparator for the lists' items.
     * @param <T> The type of the lists' items.
     * @return The list comparator.
     */
    public static <T extends @Nullable Object> Comparator<? super List<T>> toListComparator(Comparator<? super T> itemComparator) {
        Objects.requireNonNull(itemComparator, "itemComparator must not be null");
        return (o1, o2) -> StreamUtils.zip(o1.stream(), o2.stream(), itemComparator::compare)
                .filter(c -> c != 0)
                .findFirst()
                .orElseGet(() -> Integer.compare(o1.size(), o2.size()));
    }
}
