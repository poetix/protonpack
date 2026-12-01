package com.codepoetics.protonpack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

final class WindowedSpliterator<T extends @Nullable Object> implements Spliterator<List<T>> {

    static <T extends @Nullable Object> WindowedSpliterator<T> over(Spliterator<? extends T> source, int windowSize, int skip, boolean allowLesserSize) {
        return new WindowedSpliterator<>(source, windowSize, skip, allowLesserSize);
    }

    private final Spliterator<? extends T> source;
    private final int windowSize;
    private final int skip;
    private final boolean allowLesserSize;
    private final List<T> next = new ArrayList<>(); // not ArrayDeque: elements may be null
    private boolean windowSeeded;

    private WindowedSpliterator(Spliterator<? extends T> source, int windowSize, int skip, boolean allowLesserSize) {
        this.source = source;
        this.windowSize = windowSize;
        this.skip = skip;
        this.allowLesserSize = allowLesserSize;
    }

    @Override
    public boolean tryAdvance(Consumer<? super List<T>> action) {
        Objects.requireNonNull(action, "action must not be null");
        if (!windowSeeded) {
            seedWindow();
            windowSeeded = true;
        }
        if (next.isEmpty()) {
            return false;
        }

        List<T> window = new ArrayList<>(next);
        advanceWindow();
        action.accept(window);
        return true;
    }

    private void seedWindow() {
        while (next.size() < windowSize && source.tryAdvance(next::add)) {
            // keep filling
        }
        discardIfIncomplete();
    }

    private void advanceWindow() {
        for (int i = 0; i < skip && !next.isEmpty(); i++) {
            next.remove(0);
            source.tryAdvance(next::add);
        }
        discardIfIncomplete();
    }

    private void discardIfIncomplete() {
        if (!allowLesserSize && next.size() != windowSize) {
            next.clear();
        }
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
