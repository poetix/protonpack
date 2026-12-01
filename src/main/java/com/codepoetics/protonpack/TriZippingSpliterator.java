package com.codepoetics.protonpack;

import com.codepoetics.protonpack.functions.TriFunction;

import java.util.Objects;
import java.util.Spliterator;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

class TriZippingSpliterator<L extends @Nullable Object, M extends @Nullable Object, R extends @Nullable Object, O extends @Nullable Object> implements Spliterator<O> {

    static <L extends @Nullable Object, M extends @Nullable Object, R extends @Nullable Object, O extends @Nullable Object> Spliterator<O> zipping(Spliterator<L> lefts, Spliterator<M> middles, Spliterator<R> rights, TriFunction<L, M, R, O> combiner) {
        return new TriZippingSpliterator<>(lefts, middles, rights, combiner);
    }

    private final Spliterator<L> lefts;
    private final Spliterator<M> middles;
    private final Spliterator<R> rights;
    private final TriFunction<L, M, R, O> combiner;
    private boolean middleHadNext = false;
    private boolean rightHadNext = false;

    private TriZippingSpliterator(Spliterator<L> lefts, Spliterator<M> middles, Spliterator<R> rights, TriFunction<L, M, R, O> combiner) {
        this.lefts = lefts;
        this.rights = rights;
        this.middles = middles;
        this.combiner = combiner;
    }

    @Override
    public boolean tryAdvance(Consumer<? super O> action) {
        Objects.requireNonNull(action, "action must not be null");
        middleHadNext = false;
        rightHadNext = false;
        boolean leftHadNext = lefts.tryAdvance(l ->
            middles.tryAdvance(m -> {
                middleHadNext = true;
                rights.tryAdvance(r -> {
                    rightHadNext = true;
                    action.accept(combiner.apply(l, m, r));
                });
            }));

        return leftHadNext && middleHadNext && rightHadNext;
    }

    @Override
    public @Nullable Spliterator<O> trySplit() {
        return null;
    }

    @Override
    public long estimateSize() {
        return Math.min(lefts.estimateSize(), Math.min(middles.estimateSize(), rights.estimateSize()));
    }

    /**
     * What all the sources share, except that combined values are not sorted, distinct or (given a combiner that
     * can return null) non-null. SIZED survives when every source is SIZED, because the size is then the minimum.
     */
    @Override
    public int characteristics() {
        return lefts.characteristics() & middles.characteristics() & rights.characteristics()
                & ~(Spliterator.DISTINCT | Spliterator.SORTED | Spliterator.NONNULL);
    }
}
