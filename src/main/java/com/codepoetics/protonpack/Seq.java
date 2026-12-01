package com.codepoetics.protonpack;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * A sequence of values represented as nested cons pairs.
 * @param <T> The type of the values in the sequence.
 */
public interface Seq<T extends @Nullable Object> extends Streamable<T> {
    /**
     * Creates an empty sequence.
     * @param <T> The type of the values in the sequence.
     * @return The empty sequence.
     */
    static <T extends @Nullable Object> Seq<T> empty() {
        return new EmptySeq<>();
    }

    /**
     * Creates a sequence containing only one item.
     * @param item The item in the sequence.
     * @param <T> The type of the values in the sequence.
     * @return The created sequence.
     */
    static <T extends @Nullable Object> Seq<T> singleton(T item) {
        return new PairSeq<>(item, empty());
    }

    /**
     * Creates a sequence containing zero or more items, in the order given.
     * @param items The items in the sequence.
     * @param <T> The type of the items.
     * @return The created sequence.
     */
    @SafeVarargs
    static <T extends @Nullable Object> Seq<T> of(T...items) {
        Objects.requireNonNull(items, "items must not be null");
        return of(Stream.of(items)).reverse();
    }

    /**
     * Creates a sequence from an ordered list, keeping the list's order.
     * @param list The list of items to put in the sequence.
     * @param <T> The type of the items.
     * @return The created sequence.
     */
    static <T extends @Nullable Object> Seq<T> of(List<T> list) {
        Objects.requireNonNull(list, "list must not be null");
        return of(list.stream()).reverse();
    }

    /**
     * Creates a sequence from a collection. Note that the resulting sequence will be in the reverse of the collection's
     * iteration order; use {@link #of(List)} to keep a list's order.
     * @param collection The collection of items to put in the sequence.
     * @param <T> The type of the items.
     * @return The created sequence.
     */
    static <T extends @Nullable Object> Seq<T> of(Collection<T> collection) {
        Objects.requireNonNull(collection, "collection must not be null");
        return of(collection.stream());
    }

    /**
     * Creates a sequence from a stream by consing each item onto an initially empty stream. Note that the resulting sequence will be in reverse order.
     * The stream is consumed sequentially, even if it is parallel, so the result is the same either way.
     * @param stream The stream of values to put in the sequence.
     * @param <T> The type of the items.
     * @return The created sequence.
     */
    static <T extends @Nullable Object> Seq<T> of(Stream<T> stream) {
        Objects.requireNonNull(stream, "stream must not be null");
        return stream.sequential().reduce(empty(), Seq::cons, Seq::append);
    }

    /**
     * Returns this sequence in reverse order.
     * @return The reversed sequence.
     */
    default Seq<T> reverse() {
        return of(stream());
    }

    /**
     * Get the first item in the sequence.
     * @return The first item in the sequence.
     * @throws UnsupportedOperationException if the sequence is empty.
     */
    T head();

    /**
     * Get the remaining items in the sequence.
     * @return The remaining items in the sequence.
     * @throws UnsupportedOperationException if the sequence is empty.
     */
    Seq<T> tail();

    /**
     * Add an item to the start of the sequence.
     * @param item The item to add to the sequence.
     * @return The extended sequence.
     */
    Seq<T> cons(T item);

    /**
     * Append a second sequence to this sequence.
     * @param items The sequence to append to this sequence.
     * @return The two sequences concatenated.
     */
    default Seq<T> append(Seq<T> items) {
        Objects.requireNonNull(items, "items must not be null");
        return concat(items).toSeq().reverse();
    }

    /**
     * Test if the sequence is empty.
     * @return True if the sequence is empty, false otherwise.
     */
    boolean isEmpty();

    /**
     * Gets a stream of the items in the sequence, in order.
     * @return A stream of the items in the sequence.
     */
    default Stream<T> get() {
        return isEmpty()
                ? Stream.empty()
                : StreamUtils.unfold(this, s -> s.tail().isEmpty() ? Optional.empty() : Optional.of(s.tail()))
                             .map(Seq::head);
    }

    @Override
    default Seq<T> toSeq() {
        return this;
    }
}
