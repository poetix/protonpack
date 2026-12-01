package com.codepoetics.protonpack;

import java.util.Comparator;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

/**
 * Takes items while a condition holds, plus the first item for which it does not.
 * (The non-inclusive case is {@link java.util.stream.Stream#takeWhile}.)
 */
final class TakeWhileInclusiveSpliterator<T extends @Nullable Object> implements Spliterator<T> {

    private final Spliterator<T> source;
    private final Predicate<? super T> condition;
    private boolean conditionHeldSoFar = true;

    TakeWhileInclusiveSpliterator(Spliterator<T> source, Predicate<? super T> condition) {
        this.source = source;
        this.condition = condition;
    }

    @Override
    public boolean tryAdvance(Consumer<? super T> action) {
        Objects.requireNonNull(action, "action must not be null");
        return conditionHeldSoFar && source.tryAdvance(e -> {
            conditionHeldSoFar = condition.test(e);
            action.accept(e);
        });
    }

    @Override
    public @Nullable Spliterator<T> trySplit() {
        return null;
    }

    @Override
    public long estimateSize() {
        return conditionHeldSoFar ? source.estimateSize() : 0;
    }

    @Override
    public int characteristics() {
        return source.characteristics() & ~(Spliterator.SIZED | Spliterator.SUBSIZED);
    }

    @Override
    public Comparator<? super T> getComparator() {
        return source.getComparator();
    }
}
