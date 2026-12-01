package com.codepoetics.protonpack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.Consumer;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

import static java.util.function.Predicate.isEqual;

final class ListZippingSpliterator<T extends @Nullable Object, O extends @Nullable Object> implements Spliterator<O> {

    static <T extends @Nullable Object, O extends @Nullable Object> Spliterator<O> zipping(List<Spliterator<T>> spliterators, Function<List<T>, O> combiner) {
        return new ListZippingSpliterator<>(spliterators, combiner);
    }

    private final List<Spliterator<T>> spliterators;
    private final Function<List<T>, O> combiner;

    private ListZippingSpliterator(List<Spliterator<T>> spliterators, Function<List<T>, O> combiner) {
        this.spliterators = spliterators;
        this.combiner = combiner;
    }

    @Override
    public boolean tryAdvance(Consumer<? super O> action) {
        Objects.requireNonNull(action, "action must not be null");
        if (spliterators.isEmpty()) {
            return false;
        }
        List<T> acc = new ArrayList<>(spliterators.size());
        boolean hadNext = spliterators.stream()
                .map(s -> s.tryAdvance(acc::add))
                .allMatch(isEqual(Boolean.TRUE));
        if (hadNext) {
            action.accept(combiner.apply(acc));
        }
        return hadNext;
    }

    @Override
    public @Nullable Spliterator<O> trySplit() {
        return null;
    }

    @Override
    public long estimateSize() {
        // TODO: benchmark and cache?
        return spliterators.stream()
                .mapToLong(Spliterator::estimateSize)
                .min().orElse(0);
    }

    /**
     * What all the sources share, except that combined values are not sorted, distinct or (given a combiner that
     * can return null) non-null. SIZED survives when every source is SIZED, because the size is then the minimum.
     */
    @Override
    public int characteristics() {
        if (spliterators.isEmpty()) {
            return Spliterator.SIZED | Spliterator.SUBSIZED;
        }
        int shared = spliterators.stream()
                .mapToInt(Spliterator::characteristics)
                .reduce(~0, (i, j) -> i & j);
        return shared & ~(Spliterator.DISTINCT | Spliterator.SORTED | Spliterator.NONNULL);
    }
}
