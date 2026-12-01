package com.codepoetics.protonpack;

import java.util.Arrays;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

final class InterleavingSpliterator<T> implements Spliterator<T> {

    @SuppressWarnings("unchecked")
    static <T> Spliterator<T> interleaving(Spliterator<? extends T>[] spliterators, Function<@Nullable T[], Integer> selector) {
        Supplier<@Nullable T[]> bufferedValues = () -> {
            @Nullable T[] values = (@Nullable T[]) new Object[spliterators.length];

            for (int i = 0; i < spliterators.length; i++) {
                final int stableIndex = i;
                spliterators[i].tryAdvance(t -> values[stableIndex] = t);
            }

            return values;
        };

        return new InterleavingSpliterator<>(spliterators, bufferedValues, selector);
    }

    private final Spliterator<? extends T>[] spliterators;
    private final Supplier<@Nullable T[]> bufferSupplier;
    private @Nullable T @Nullable [] buffer;
    private final Function<@Nullable T[], Integer> selector;

    private InterleavingSpliterator(Spliterator<? extends T>[] spliterators, Supplier<@Nullable T[]> bufferSupplier, Function<@Nullable T[], Integer> selector) {
        this.spliterators = spliterators;
        this.bufferSupplier = bufferSupplier;
        this.selector = selector;
    }

    @Override
    public boolean tryAdvance(Consumer<? super T> action) {
        Objects.requireNonNull(action, "action must not be null");
        @Nullable T[] values = buffer;
        if (values == null) {
            values = bufferSupplier.get();
            buffer = values;
        }

        if (Arrays.stream(values).allMatch(Objects::isNull)) {
            return false;
        }

        @Nullable T[] current = values;
        int selected = selector.apply(current);
        action.accept(current[selected]);

        if (!spliterators[selected].tryAdvance(t -> current[selected] = t)) {
            current[selected] = null;
        }

        return true;
    }

    @Override
    public @Nullable Spliterator<T> trySplit() {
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
