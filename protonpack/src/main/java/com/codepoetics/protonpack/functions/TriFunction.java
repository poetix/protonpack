package com.codepoetics.protonpack.functions;

import java.util.Objects;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

/**
 * A function of three arguments, used by
 * {@link com.codepoetics.protonpack.StreamUtils#zip(java.util.stream.Stream, java.util.stream.Stream, java.util.stream.Stream, TriFunction)}.
 * @param <A> The type of the first argument.
 * @param <B> The type of the second argument.
 * @param <C> The type of the third argument.
 * @param <R> The type of the result.
 */
@FunctionalInterface
public interface TriFunction<A extends @Nullable Object, B extends @Nullable Object, C extends @Nullable Object, R extends @Nullable Object> {

    /**
     * Applies this function to the given arguments.
     * @param a The first argument.
     * @param b The second argument.
     * @param c The third argument.
     * @return The result.
     */
    R apply(A a, B b, C c);

    /**
     * Creates a function that applies this function, then applies {@code after} to its result.
     * @param after The function to apply to this function's result.
     * @param <V> The type of the result of {@code after}.
     * @return The composed function.
     */
    default <V extends @Nullable Object> TriFunction<A, B, C, V> andThen(
            Function<? super R, ? extends V> after) {
        Objects.requireNonNull(after, "after must not be null");
        return (A a, B b, C c) -> after.apply(apply(a, b, c));
    }
}
