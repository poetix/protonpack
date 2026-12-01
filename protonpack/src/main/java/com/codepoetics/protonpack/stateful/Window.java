package com.codepoetics.protonpack.stateful;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * An immutable ring buffer of the last {@code size} items seen.
 */
record Window<T>(int size, int count, int index, List<T> contents) {

  static <T> Window<T> initialise(int size) {
    return new Window<>(size, 0, 0, Collections.nCopies(size, null));
  }

  Window<T> add(T item) {
    List<T> newContents = new ArrayList<>(contents);
    newContents.set(index, item);

    int newIndex = (index + 1) % size;
    int newCount = Math.min(count + 1, size);

    return new Window<>(size, newCount, newIndex, newContents);
  }

  <R> Stream<R> reduce(Function<Stream<T>, R> reducer) {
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
