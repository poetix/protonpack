package com.codepoetics.protonpack;

import java.util.Comparator;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

/**
 * Skips items up to and including the first item that meets a condition.
 * (The non-inclusive case is {@link java.util.stream.Stream#dropWhile}.)
 */
final class SkipUntilInclusiveSpliterator<T extends @Nullable Object> implements Spliterator<T> {

    private final Spliterator<T> source;
    private final Predicate<? super T> condition;
    private boolean conditionMet = false;

    SkipUntilInclusiveSpliterator(Spliterator<T> source, Predicate<? super T> condition) {
        this.source = source;
        this.condition = condition;
    }

    @Override
    public boolean tryAdvance(Consumer<? super T> action) {
        Objects.requireNonNull(action, "action must not be null");
        while (!conditionMet) {
            if (!source.tryAdvance(e -> conditionMet = condition.test(e))) {
                return false;
            }
        }
        return source.tryAdvance(action);
    }

    @Override
    public void forEachRemaining(Consumer<? super T> action) {
        Objects.requireNonNull(action, "action must not be null");
        while (!conditionMet) {
            if (!source.tryAdvance(e -> conditionMet = condition.test(e))) {
                return;
            }
        }
        source.forEachRemaining(action);
    }

    @Override
    public @Nullable Spliterator<T> trySplit() {
        return null;
    }

    @Override
    public long estimateSize() {
        return conditionMet ? source.estimateSize() : Long.MAX_VALUE;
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
