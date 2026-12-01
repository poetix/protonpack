package com.codepoetics.protonpack;

import com.codepoetics.protonpack.selectors.ListSelector;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * Backs both {@code StreamUtils.interleave}, whose selector is given the buffer array itself, and
 * {@code StreamUtils.interleaveBy}, whose selector is given an unmodifiable snapshot of it as a list.
 */
final class InterleavingSpliterator<T> implements Spliterator<T> {

    /** Chooses the index to take next, given the buffer. The buffer is reused between calls. */
    private interface Chooser<T> {
        int choose(@Nullable T[] buffer);
    }

    /** The legacy path: the selector is given the buffer, an {@code Object[]}, and the result is not checked. */
    static <T> Spliterator<T> interleaving(Spliterator<? extends T>[] spliterators, Function<@Nullable T[], Integer> selector) {
        return new InterleavingSpliterator<>(spliterators, selector::apply);
    }

    /** The list path: the selector is given a snapshot of the buffer, and the index it returns is checked. */
    static <T> Spliterator<T> interleavingBy(Spliterator<? extends T>[] spliterators, ListSelector<? super T> selector) {
        return new InterleavingSpliterator<T>(spliterators, buffer -> checkedSelect(selector, buffer));
    }

    // T[] is a U[] for any supertype U of T, so the snapshot can be typed for the selector without a cast.
    private static <U> int checkedSelect(ListSelector<U> selector, @Nullable U[] buffer) {
        List<@Nullable U> options = Collections.<@Nullable U>unmodifiableList(Arrays.<@Nullable U>asList(buffer.clone()));
        int selected = selector.select(options);
        if (selected < 0 || selected >= buffer.length) {
            throw new IndexOutOfBoundsException("selector returned index " + selected + ", but there are "
                    + buffer.length + " streams");
        }
        if (buffer[selected] == null) {
            throw new IllegalStateException("selector returned index " + selected
                    + ", but that stream has no more values");
        }
        return selected;
    }

    private final Spliterator<? extends T>[] spliterators;
    private final Chooser<T> chooser;
    private @Nullable T @Nullable [] buffer;

    private InterleavingSpliterator(Spliterator<? extends T>[] spliterators, Chooser<T> chooser) {
        this.spliterators = spliterators;
        this.chooser = chooser;
    }

    // An Object[], whatever T is: the legacy selector is given this array, as it always has been.
    @SuppressWarnings("unchecked")
    private @Nullable T[] fillBuffer() {
        @Nullable T[] values = (@Nullable T[]) new Object[spliterators.length];

        for (int i = 0; i < spliterators.length; i++) {
            final int stableIndex = i;
            spliterators[i].tryAdvance(t -> values[stableIndex] = t);
        }

        return values;
    }

    @Override
    public boolean tryAdvance(Consumer<? super T> action) {
        Objects.requireNonNull(action, "action must not be null");
        @Nullable T[] values = buffer;
        if (values == null) {
            values = fillBuffer();
            buffer = values;
        }

        if (Arrays.stream(values).allMatch(Objects::isNull)) {
            return false;
        }

        @Nullable T[] current = values;
        int selected = chooser.choose(current);
        action.accept(current[selected]);

        if (!spliterators[selected].tryAdvance(t -> current[selected] = t)) {
            current[selected] = null;
        }

        return true;
    }

    @Override
    public @Nullable Spliterator<T> trySplit() {
        return null;
    }

    @Override
    public long estimateSize() {
        if (Stream.of(spliterators).anyMatch(s -> s.estimateSize() == Long.MAX_VALUE)) {
            return Long.MAX_VALUE;
        }
        return Stream.of(spliterators).mapToLong(Spliterator::estimateSize).sum();
    }

    /**
     * Ordered if every source is. Not SIZED: a source holding a null is treated as finished.
     */
    @Override
    public int characteristics() {
        return Stream.of(spliterators).allMatch(s -> s.hasCharacteristics(Spliterator.ORDERED))
                ? Spliterator.ORDERED
                : 0;
    }
}
