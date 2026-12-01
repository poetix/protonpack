package com.codepoetics.protonpack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Spliterator;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

final class GroupRunsSpliterator<T> implements Spliterator<List<T>> {

    private final Spliterator<? extends T> source;
    private final Comparator<? super T> comparator;

    private Optional<T> last = Optional.empty();
    private @Nullable T current;

    GroupRunsSpliterator(Spliterator<? extends T> source, Comparator<? super T> comparator) {
        this.source = source;
        this.comparator = comparator;
    }

    @Override
    public boolean tryAdvance(Consumer<? super List<T>> action) {
        Objects.requireNonNull(action, "action must not be null");
        List<T> neighbours = new ArrayList<>();
        last.ifPresent(neighbours::add);

        while (source.tryAdvance(i -> current = i)) {
            T item = Objects.requireNonNull(current, "groupRuns does not support null elements");
            boolean runBroken = !itemBelongsToRun(item);
            last = Optional.of(item);

            if (runBroken) {
                action.accept(neighbours);
                return true;
            }
            neighbours.add(item);
        }
        return flushRemainingNeighbours(action, neighbours);
    }

    private boolean flushRemainingNeighbours(Consumer<? super List<T>> action, List<T> neighbours) {
        if (neighbours.isEmpty()) {
            return false;
        }
        action.accept(neighbours);
        last = Optional.empty();
        return true;
    }

    private boolean itemBelongsToRun(T item) {
        return last.map(lastItem -> comparator.compare(item, lastItem) == 0).orElse(true);
    }

    @Override
    public @Nullable Spliterator<List<T>> trySplit() {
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
