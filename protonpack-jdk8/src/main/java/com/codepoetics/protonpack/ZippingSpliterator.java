package com.codepoetics.protonpack;

import java.util.Objects;
import java.util.Spliterator;
import java.util.function.BiFunction;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

class ZippingSpliterator<L extends @Nullable Object, R extends @Nullable Object, O extends @Nullable Object> implements Spliterator<O> {

    static <L extends @Nullable Object, R extends @Nullable Object, O extends @Nullable Object> Spliterator<O> zipping(Spliterator<L> lefts, Spliterator<R> rights, BiFunction<L, R, O> combiner) {
        return new ZippingSpliterator<>(lefts, rights, combiner);
    }

    private final Spliterator<L> lefts;
    private final Spliterator<R> rights;
    private final BiFunction<L, R, O> combiner;
    private boolean rightHadNext = false;

    private ZippingSpliterator(Spliterator<L> lefts, Spliterator<R> rights, BiFunction<L, R, O> combiner) {
        this.lefts = lefts;
        this.rights = rights;
        this.combiner = combiner;
    }

    @Override
    public boolean tryAdvance(Consumer<? super O> action) {
        Objects.requireNonNull(action, "action must not be null");
        rightHadNext = false;
        boolean leftHadNext = lefts.tryAdvance(l ->
            rights.tryAdvance(r -> {
                rightHadNext = true;
                action.accept(combiner.apply(l, r));
            }));
        return leftHadNext && rightHadNext;
    }

    @Override
    public @Nullable Spliterator<O> trySplit() {
        return null;
    }

    @Override
    public long estimateSize() {
        return Math.min(lefts.estimateSize(), rights.estimateSize());
    }

    /**
     * What all the sources share, except that combined values are not sorted, distinct or (given a combiner that
     * can return null) non-null. SIZED survives when every source is SIZED, because the size is then the minimum.
     */
    @Override
    public int characteristics() {
        return lefts.characteristics() & rights.characteristics()
                & ~(Spliterator.DISTINCT | Spliterator.SORTED | Spliterator.NONNULL);
    }
}
