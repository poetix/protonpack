package com.codepoetics.protonpack.selectors;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Chooses which value to take next when interleaving streams with
 * {@link com.codepoetics.protonpack.StreamUtils#interleaveBy(ListSelector, java.util.stream.Stream[])}.
 * <p>
 * Unlike {@link Selector}, which is given an array, a {@code ListSelector} is given a list, so it can be written as
 * a lambda for a particular element type:
 * <pre>{@code
 * ListSelector<String> shortestFirst = options -> ...;
 * }</pre>
 * Every {@link Selector}, including those made by {@link Selectors}, is also a {@code ListSelector}.
 * @param <T> The type of the values.
 */
@FunctionalInterface
public interface ListSelector<T> {

    /**
     * Chooses the value to take next.
     * <p>
     * {@code options} holds one entry per source stream, in the order the streams were given: the next value of
     * that stream, or null if the stream has no more values. It is only passed while at least one entry is
     * non-null. It is an unmodifiable snapshot: it does not change after this call returns, so a selector may keep
     * it, and a later call is given a new list.
     * @param options The next value of each source stream, or null for each stream that has run out.
     * @return The index of the value to take, which must be the index of a non-null entry in {@code options}.
     */
    int select(List<@Nullable T> options);
}
