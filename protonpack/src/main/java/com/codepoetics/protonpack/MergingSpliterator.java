package com.codepoetics.protonpack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

final class MergingSpliterator<T extends @Nullable Object, O extends @Nullable Object> implements Spliterator<O> {

    static <T extends @Nullable Object, O extends @Nullable Object> Spliterator<O> merging(Spliterator<? extends T>[] sources, Supplier<? extends O> unitSupplier, BiFunction<? super O, ? super T, ? extends O> merger) {
        return new MergingSpliterator<>(sources, unitSupplier, merger);
    }

    private final Spliterator<? extends T>[] sources;
    private final Supplier<? extends O> unitSupplier;
    private final BiFunction<? super O, ? super T, ? extends O> merger;

    private MergingSpliterator(Spliterator<? extends T>[] sources, Supplier<? extends O> unitSupplier, BiFunction<? super O, ? super T, ? extends O> merger) {
        this.sources = sources;
        this.unitSupplier = unitSupplier;
        this.merger = merger;
    }

    @Override
    public boolean tryAdvance(Consumer<? super O> action) {
        Objects.requireNonNull(action, "action must not be null");
        List<T> mergeables = new ArrayList<>(sources.length);
        Stream.of(sources).forEach(s -> s.tryAdvance(mergeables::add));

        if (mergeables.isEmpty()) {
            return false;
        }

        O unit = unitSupplier.get();

        O merged = unit;
        for (T mergeable : mergeables) {
            merged = merger.apply(merged, mergeable);
        }
        action.accept(merged);
        return true;
    }

    @Override
    public @Nullable Spliterator<O> trySplit() {
        return null;
    }

    @Override
    public long estimateSize() {
        return Stream.of(sources).mapToLong(Spliterator::estimateSize).max().orElse(0L);
    }

    /**
     * Ordered if every source is. Merged values come from the caller's merger, so they may be null.
     */
    @Override
    public int characteristics() {
        return Stream.of(sources).allMatch(s -> s.hasCharacteristics(Spliterator.ORDERED))
                ? Spliterator.ORDERED
                : 0;
    }
}
