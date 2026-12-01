package com.codepoetics.protonpack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.ListIterator;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * A sequence of values represented as nested cons pairs.
 * <p>
 * Sealed: a sequence is either {@link Empty}, or a {@link Cons} of a head item followed by another sequence. Both
 * are public, so a sequence can be taken apart by pattern matching, for example
 * {@code seq instanceof Seq.Cons<T> cons}, or on Java 21 and later an exhaustive {@code switch} with the cases
 * {@code Seq.Empty<T> e} and {@code Seq.Cons<T>(var head, var tail)}.
 * <p>
 * Sequences are equal if they hold equal items in the same order. A sequence prints as its items in parentheses,
 * for example {@code (1,2,3)}, or {@code ()} when empty.
 * @param <T> The type of the values in the sequence.
 */
public sealed interface Seq<T extends @Nullable Object> extends Streamable<T> permits Seq.Empty, Seq.Cons {

    /**
     * The empty sequence. There is only one instance, returned by {@link Seq#empty()}; this class cannot be
     * instantiated from outside.
     * @param <T> The type of the values that are not in the sequence.
     */
    final class Empty<T extends @Nullable Object> implements Seq<T> {

        private static final Empty<?> INSTANCE = new Empty<>();

        private Empty() {
        }

        /**
         * Always throws, because the empty sequence has no head.
         * @return Never returns.
         * @throws UnsupportedOperationException always.
         */
        @Override
        public T head() {
            throw new UnsupportedOperationException("Empty sequence has no head");
        }

        /**
         * Always throws, because the empty sequence has no tail.
         * @return Never returns.
         * @throws UnsupportedOperationException always.
         */
        @Override
        public Seq<T> tail() {
            throw new UnsupportedOperationException("Empty sequence has no tail");
        }

        @Override
        public Seq<T> cons(T item) {
            return new Cons<>(item, this);
        }

        @Override
        public boolean isEmpty() {
            return true;
        }

        /**
         * Tests whether another object is an empty sequence.
         * @param o The object to compare with.
         * @return True if {@code o} is an empty sequence.
         */
        @Override
        public boolean equals(@Nullable Object o) {
            return o instanceof Seq<?> other && other.isEmpty();
        }

        /**
         * The hash code of the empty sequence.
         * @return Zero.
         */
        @Override
        public int hashCode() {
            return 0;
        }

        /**
         * Describes the empty sequence.
         * @return {@code ()}.
         */
        @Override
        public String toString() {
            return "()";
        }
    }

    /**
     * A non-empty sequence: a head item followed by the rest of the sequence.
     * @param head The first item in the sequence.
     * @param tail The remaining items in the sequence.
     * @param <T> The type of the values in the sequence.
     */
    record Cons<T extends @Nullable Object>(T head, Seq<T> tail) implements Seq<T> {

        /**
         * Creates a sequence from a head item and the sequence that follows it.
         * @param head The first item in the sequence.
         * @param tail The remaining items in the sequence.
         */
        public Cons {
            Objects.requireNonNull(tail, "tail must not be null");
        }

        @Override
        public Seq<T> cons(T item) {
            return new Cons<>(item, this);
        }

        @Override
        public boolean isEmpty() {
            return false;
        }

        /**
         * Tests whether another object is a sequence holding equal items in the same order. Walks the two
         * sequences in a loop, so the length of a sequence is not limited by the depth of the call stack.
         * @param o The object to compare with.
         * @return True if {@code o} is a non-empty sequence equal to this one.
         */
        @Override
        public boolean equals(@Nullable Object o) {
            if (!(o instanceof Cons<?> other)) {
                return false;
            }
            Seq<?> left = this;
            Seq<?> right = other;
            while (left instanceof Cons<?> l && right instanceof Cons<?> r) {
                if (l == r) {
                    return true;
                }
                if (!Objects.equals(l.head, r.head)) {
                    return false;
                }
                left = l.tail;
                right = r.tail;
            }
            return left.isEmpty() && right.isEmpty();
        }

        /**
         * A hash code computed from the items in order, in a loop.
         * @return The hash code.
         */
        @Override
        public int hashCode() {
            int result = 0;
            Seq<?> rest = this;
            while (rest instanceof Cons<?> cons) {
                result = 31 * result + Objects.hashCode(cons.head);
                rest = cons.tail;
            }
            return result;
        }

        /**
         * Describes the sequence as its items, in order, in parentheses.
         * @return For example {@code (1,2,3)}.
         */
        @Override
        public String toString() {
            return stream().map(String::valueOf).collect(Collectors.joining(",", "(", ")"));
        }
    }

    /**
     * Gets the empty sequence. Every call returns the same instance.
     * @param <T> The type of the values in the sequence.
     * @return The empty sequence.
     */
    @SuppressWarnings("unchecked")
    static <T extends @Nullable Object> Seq<T> empty() {
        return (Seq<T>) Empty.INSTANCE;
    }

    /**
     * Creates a sequence containing only one item.
     * @param item The item in the sequence.
     * @param <T> The type of the values in the sequence.
     * @return The created sequence.
     */
    static <T extends @Nullable Object> Seq<T> singleton(T item) {
        return new Cons<>(item, empty());
    }

    /**
     * Creates a sequence containing zero or more items, in the order given: {@code Seq.of(1, 2, 3)} is
     * {@code (1,2,3)}.
     * @param items The items in the sequence.
     * @param <T> The type of the items.
     * @return The created sequence.
     */
    @SafeVarargs
    static <T extends @Nullable Object> Seq<T> of(T... items) {
        Objects.requireNonNull(items, "items must not be null");
        return consFromEnd(Arrays.asList(items).listIterator(items.length));
    }

    /**
     * Creates a sequence from a list, in the list's order: a list of 1, 2, 3 gives {@code (1,2,3)}.
     * @param list The list of items to put in the sequence.
     * @param <T> The type of the items.
     * @return The created sequence.
     */
    static <T extends @Nullable Object> Seq<T> of(List<? extends T> list) {
        Objects.requireNonNull(list, "list must not be null");
        return consFromEnd(list.listIterator(list.size()));
    }

    /**
     * Creates a sequence from a collection, in the collection's iteration order: a {@link java.util.LinkedHashSet}
     * of 1, 2, 3 gives {@code (1,2,3)}. (Before protonpack 2.0 this gave the reverse of the iteration order.)
     * @param collection The collection of items to put in the sequence.
     * @param <T> The type of the items.
     * @return The created sequence.
     */
    static <T extends @Nullable Object> Seq<T> of(Collection<? extends T> collection) {
        Objects.requireNonNull(collection, "collection must not be null");
        List<? extends T> items = new ArrayList<>(collection);
        return consFromEnd(items.listIterator(items.size()));
    }

    /**
     * Creates a sequence from a stream by consing each item onto an initially empty sequence, so the resulting
     * sequence is in the <em>reverse</em> of the stream's encounter order: a stream of 1, 2, 3 gives {@code (3,2,1)}.
     * Use {@link #of(List)} or {@link #of(Collection)} for a sequence in the source's order.
     *
     * <p>The stream is consumed sequentially, even if it is parallel, so the result is the same either way.
     * @param stream The stream of values to put in the sequence.
     * @param <T> The type of the items.
     * @return The created sequence.
     */
    static <T extends @Nullable Object> Seq<T> of(Stream<? extends T> stream) {
        Objects.requireNonNull(stream, "stream must not be null");
        return stream.sequential().reduce(empty(), Seq::cons, Seq::append);
    }

    private static <T extends @Nullable Object> Seq<T> consFromEnd(ListIterator<? extends T> fromEnd) {
        Seq<T> result = empty();
        while (fromEnd.hasPrevious()) {
            result = result.cons(fromEnd.previous());
        }
        return result;
    }

    /**
     * Returns this sequence in reverse order: the reverse of {@code (1,2,3)} is {@code (3,2,1)}. Implemented as
     * {@code Seq.of(stream())}, which conses the items in order onto an empty sequence.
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
     * Append a second sequence to this sequence: {@code (1,2)} appended with {@code (3,4)} is {@code (1,2,3,4)}.
     * @param items The sequence to append to this sequence.
     * @return The two sequences concatenated.
     */
    default Seq<T> append(Seq<? extends T> items) {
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
        return Stream.iterate(this, s -> !s.isEmpty(), Seq::tail).map(Seq::head);
    }

    /**
     * Returns this sequence unchanged: unlike {@link Streamable#toSeq()}, which reverses the encounter order, a
     * sequence is already a sequence.
     * @return This sequence.
     */
    @Override
    default Seq<T> toSeq() {
        return this;
    }
}
