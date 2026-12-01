package com.codepoetics.protonpack.selectors;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

/**
 * Chooses which value to take next when interleaving streams with
 * {@link com.codepoetics.protonpack.StreamUtils#interleave(Function, java.util.stream.Stream[])} or
 * {@link com.codepoetics.protonpack.StreamUtils#interleaveBy(ListSelector, java.util.stream.Stream[])}.
 * It is given an array holding the next value from each stream, with null for each stream that has run out,
 * and returns the index of the value to take. It is only called while at least one value is non-null, and must
 * return the index of a non-null value.
 * <p>
 * The array passed to {@link #apply} is an {@code Object[]}, whatever {@code T} is, because the element type is
 * not known at run time. The selectors made by {@link Selectors} are written inside generic methods, where
 * {@code T[]} is {@code Object[]}, and so work. A selector written as a lambda or class for a particular element
 * type ({@code Selector<String> s = options -> ...}) takes a {@code String[]}, and fails with
 * {@link ClassCastException} when it is called. Write such a selector as a {@link ListSelector} instead.
 * @param <T> The type of the values.
 */
@FunctionalInterface
public interface Selector<T> extends Function<@Nullable T[], Integer>, ListSelector<T> {

    /**
     * Copies {@code options} into an {@code Object[]} and passes it to {@link #apply}, so that a {@code Selector}
     * can be used wherever a {@link ListSelector} is expected. The array has the same limitation as in
     * {@code StreamUtils.interleave}: see the description of this interface.
     * @param options The next value of each source stream, or null for each stream that has run out.
     * @return The index returned by {@link #apply}.
     * @throws NullPointerException if {@link #apply} returns null.
     */
    @Override
    @SuppressWarnings("unchecked")
    default int select(List<@Nullable T> options) {
        Objects.requireNonNull(options, "options must not be null");
        // toArray(new Object[0]), not toArray(): on Java 8 some lists return an array of their element type from toArray().
        return apply((@Nullable T[]) options.toArray(new Object[0]));
    }
}
