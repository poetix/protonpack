package com.codepoetics.protonpack;

import java.util.Arrays;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

final class InterleavingSpliterator<T> implements Spliterator<T> {

    @SuppressWarnings("unchecked")
    static <T> Spliterator<T> interleaving(Spliterator<T>[] spliterators, Function<T[], Integer> selector) {
        Supplier<T[]> bufferedValues = () -> {
            T[] values = (T[]) new Object[spliterators.length];

            for (int i=0; i<spliterators.length; i++) {
                final int stableIndex = i;
                spliterators[i].tryAdvance(t -> values[stableIndex] = t);
            }

            return values;
        };

        return new InterleavingSpliterator<>(spliterators, bufferedValues, selector);
    }

    private final Spliterator<T>[] spliterators;
    private final Supplier<T[]> bufferSupplier;
    private T[] buffer;
    private final Function<T[], Integer> selector;

    private InterleavingSpliterator(Spliterator<T>[] spliterators, Supplier<T[]> bufferSupplier, Function<T[], Integer> selector) {
        this.spliterators = spliterators;
        this.bufferSupplier = bufferSupplier;
        this.selector = selector;
    }

    @Override
    public boolean tryAdvance(Consumer<? super T> action) {
        if (buffer == null) {
            buffer = bufferSupplier.get();
        }

        if (Arrays.stream(buffer).allMatch(Objects::isNull)) {
            return false;
        }

        int selected = selector.apply(buffer);
        action.accept(buffer[selected]);

        if (!spliterators[selected].tryAdvance(t -> buffer[selected] = t)) {
            buffer[selected] = null;
        }

        return true;
    }

    @Override
    public Spliterator<T> trySplit() {
        return null;
    }

    @Override
    public long estimateSize() {
        if (Stream.of(spliterators).anyMatch(s -> s.estimateSize() == Long.MAX_VALUE)) {
            return Long.MAX_VALUE;
        }
        return Stream.of(spliterators).mapToLong(Spliterator::estimateSize).sum();
    }

    /**
     * Ordered if every source is. Not SIZED: a source holding a null is treated as finished.
     */
    @Override
    public int characteristics() {
        return Stream.of(spliterators).allMatch(s -> s.hasCharacteristics(Spliterator.ORDERED))
                ? Spliterator.ORDERED
                : 0;
    }
}
