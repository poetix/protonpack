package com.codepoetics.protonpack;

import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

class WindowedSpliterator<T extends @Nullable Object> implements Spliterator<List<T>> {
    private final Spliterator<T> source;
    private final int windowSize;
    private int overlap;
    private boolean allowLesserSize;
    List<T> queue = new LinkedList<>();
    List<T> next = new LinkedList<>();
    private boolean windowSeeded;

  WindowedSpliterator(Spliterator<T> input, int windowSize, int overlap, boolean allowLesserSize) {
        source = input;

        this.windowSize = windowSize;
        this.overlap = overlap;
        this.allowLesserSize = allowLesserSize;
    }

    static <T extends @Nullable Object> WindowedSpliterator<T> over(Spliterator<T> source, int windowSize, int overlap, boolean allowLesserSize) {
        return new WindowedSpliterator<>(source, windowSize, overlap, allowLesserSize);
    }

    private boolean hasNext() {
        if (!windowSeeded) {
            seedWindow();

            windowSeeded = true;
        }

        return next.size() > 0;
    }

    private void nextWindow() {
        for (int i = 0; i < overlap; i++) {
            if(next.isEmpty()){
                return;
            }

            next.remove(0);

            source.tryAdvance(next::add);
        }
    }

    private void seedWindow() {
        int window = windowSize;

        while (source.tryAdvance(next::add)) {
            window--;

            if (window == 0) {
                return;
            }
        }

        if (next.size() != windowSize && !allowLesserSize) {
            next.clear();
        }
    }

    private List<T> next() {
        queue = new LinkedList<>(next);

        nextWindow();

        if (!allowLesserSize) {
            if (next.size() != windowSize) {
                next.clear();
            }
        }

        return queue;
    }

    @Override
    public boolean tryAdvance(Consumer<? super List<T>> action) {
        Objects.requireNonNull(action, "action must not be null");
        if (hasNext()) {
            action.accept(next());

            return true;
        }

        return false;
    }

    @Override
    public @Nullable Spliterator<List<T>> trySplit() {
        return null;
    }

    @Override
    public long estimateSize() {
        long sourceSize = source.estimateSize();
        if (sourceSize == 0) {
            return 0;
        }
        if (sourceSize <= windowSize) {
            return 1;
        }
        return sourceSize - windowSize;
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
