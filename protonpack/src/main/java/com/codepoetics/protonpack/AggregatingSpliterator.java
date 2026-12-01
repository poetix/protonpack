package com.codepoetics.protonpack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

final class AggregatingSpliterator<I extends @Nullable Object> implements Spliterator<List<I>> {

    private final Spliterator<? extends I> source;
    private final BiPredicate<? super List<I>, ? super I> condition;
    private boolean wasSameSlide;

    private List<I> currentSlide = new ArrayList<>();

    AggregatingSpliterator(Spliterator<? extends I> source, BiPredicate<? super List<I>, ? super I> predicate) {
        this.source = source;
        this.condition = predicate;
    }

    @Override
    public boolean tryAdvance(Consumer<? super List<I>> action) {
        Objects.requireNonNull(action, "action must not be null");
        boolean hadElements;
        do {
            hadElements = source.tryAdvance(curElem -> {
                wasSameSlide = isSameSlide(curElem);
                if (!wasSameSlide) {
                    action.accept(currentSlide);
                    currentSlide = new ArrayList<>();
                }
                currentSlide.add(curElem);
            });
        } while (wasSameSlide && hadElements);

        if (hadElements) {
            return true; // the loop only stops on a source element when it has just passed a finished slide to action
        }
        if (currentSlide.isEmpty()) {
            return false;
        }
        action.accept(currentSlide);
        currentSlide = new ArrayList<>();
        return true;
    }

    private boolean isSameSlide(I curEl) {
        return currentSlide.isEmpty() || condition.test(currentSlide, curEl);
    }

    @Override
    public @Nullable Spliterator<List<I>> trySplit() {
        return null;
    }

    @Override
    public long estimateSize() {
        return source.estimateSize();
    }

    /**
     * Each list is a new non-null object, so only the source's order and distinctness carry over. SORTED does not:
     * lists of sorted items are not reliably in lexicographic order (e.g. [1, 1] then [1]).
     */
    @Override
    public int characteristics() {
        return (source.characteristics() & (Spliterator.ORDERED | Spliterator.DISTINCT | Spliterator.IMMUTABLE))
                | Spliterator.NONNULL;
    }
}
