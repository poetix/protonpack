package com.codepoetics.protonpack.selectors;

import java.util.function.Function;

import org.jspecify.annotations.Nullable;

/**
 * Chooses which value to take next when interleaving streams with
 * {@link com.codepoetics.protonpack.StreamUtils#interleave(Function, java.util.stream.Stream[])}.
 * It is given an array holding the next value from each stream, with null for each stream that has run out,
 * and returns the index of the value to take. It is only called while at least one value is non-null, and must
 * return the index of a non-null value.
 * @param <T> The type of the values.
 */
@FunctionalInterface
public interface Selector<T> extends Function<@Nullable T[], Integer> {
}
