package com.codepoetics.protonpack.stateful;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * An immutable ring buffer of the last {@code size} items seen.
 */
record Window<T extends @Nullable Object>(int size, int count, int index, List<T> contents) {

    // Empty slots hold null until the window fills, and reduce() reads the contents only once it has.
    @SuppressWarnings("NullAway")
    static <T extends @Nullable Object> Window<T> initialise(int size) {
        return new Window<>(size, 0, 0, Collections.nCopies(size, null));
    }

    Window<T> add(T item) {
        List<T> newContents = new ArrayList<>(contents);
        newContents.set(index, item);

        int newIndex = (index + 1) % size;
        int newCount = Math.min(count + 1, size);

        return new Window<>(size, newCount, newIndex, newContents);
    }

    <R> Stream<R> reduce(Function<? super Stream<T>, ? extends R> reducer) {
        if (count < size) {
            return Stream.empty();
        }
        try (Stream<T> windowStream = Stream.concat(
                IntStream.range(index, size).mapToObj(contents::get),
                IntStream.range(0, index).mapToObj(contents::get))) {
            return Stream.of(reducer.apply(windowStream));
        }
    }
}
