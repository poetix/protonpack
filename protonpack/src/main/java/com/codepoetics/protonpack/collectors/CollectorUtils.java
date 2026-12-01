package com.codepoetics.protonpack.collectors;

import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.stream.Collector;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

/**
 * Utility class providing some collectors.
 */
public final class CollectorUtils {

    private CollectorUtils() {
    }

    /**
     * Find the item for which the supplied projection returns the maximum value.
     * @param projection The projection to apply to each item.
     * @param <T> The type of each item.
     * @param <Y> The type of the projected value to compare on.
     * @return The collector.
     * @deprecated Use {@link Collectors#maxBy(Comparator)} with {@link Comparator#comparing(Function)}:
     * {@code Collectors.maxBy(Comparator.comparing(projection))}.
     */
    @Deprecated(since = "2.0")
    public static <T, Y extends Comparable<? super Y>> Collector<T, ?, Optional<T>> maxBy(Function<? super T, ? extends Y> projection) {
        Objects.requireNonNull(projection, "projection must not be null");
        return Collectors.maxBy(Comparator.comparing(projection));
    }

    /**
     * Find the item for which the supplied projection returns the maximum value (variant for non-naturally-comparable
     * projected values).
     * @param projection The projection to apply to each item.
     * @param comparator The comparator to use to compare the projected values.
     * @param <T> The type of each item.
     * @param <Y> The type of the projected value to compare on.
     * @return The collector.
     * @deprecated Use {@link Collectors#maxBy(Comparator)} with {@link Comparator#comparing(Function, Comparator)}:
     * {@code Collectors.maxBy(Comparator.comparing(projection, comparator))}.
     */
    @Deprecated(since = "2.0")
    public static <T, Y> Collector<T, ?, Optional<T>>
    maxBy(Function<? super T, ? extends Y> projection, Comparator<? super Y> comparator) {
        Objects.requireNonNull(projection, "projection must not be null");
        Objects.requireNonNull(comparator, "comparator must not be null");
        return Collectors.maxBy((a, b) -> {
            Y element1 = projection.apply(a);
            Y element2 = projection.apply(b);

            return comparator.compare(element1, element2);
        });
    }

    /**
     * Find the item for which the supplied projection returns the minimum value.
     * @param projection The projection to apply to each item.
     * @param <T> The type of each item.
     * @param <Y> The type of the projected value to compare on.
     * @return The collector.
     * @deprecated Use {@link Collectors#minBy(Comparator)} with {@link Comparator#comparing(Function)}:
     * {@code Collectors.minBy(Comparator.comparing(projection))}.
     */
    @Deprecated(since = "2.0")
    public static <T, Y extends Comparable<? super Y>> Collector<T, ?, Optional<T>> minBy(Function<? super T, ? extends Y> projection) {
        Objects.requireNonNull(projection, "projection must not be null");
        return Collectors.minBy(Comparator.comparing(projection));
    }

    /**
     * Find the item for which the supplied projection returns the minimum value (variant for non-naturally-comparable
     * projected values).
     * @param projection The projection to apply to each item.
     * @param comparator The comparator to use to compare the projected values.
     * @param <T> The type of each item.
     * @param <Y> The type of the projected value to compare on.
     * @return The collector.
     * @deprecated Use {@link Collectors#minBy(Comparator)} with {@link Comparator#comparing(Function, Comparator)}:
     * {@code Collectors.minBy(Comparator.comparing(projection, comparator))}.
     */
    @Deprecated(since = "2.0")
    public static <T, Y> Collector<T, ?, Optional<T>>
    minBy(Function<? super T, ? extends Y> projection, Comparator<? super Y> comparator) {
        Objects.requireNonNull(projection, "projection must not be null");
        Objects.requireNonNull(comparator, "comparator must not be null");
        return Collectors.minBy((a, b) -> {
            Y element1 = projection.apply(a);
            Y element2 = projection.apply(b);

            return comparator.compare(element1, element2);
        });
    }

    /**
     * A collector that returns the single member of a stream (if present), or throws a
     * {@link com.codepoetics.protonpack.collectors.NonUniqueValueException} if more
     * than one item is found. Null items are ignored.
     * @param <T> The type of the items in the stream.
     * @return The collector.
     */
    public static <T> Collector<@Nullable T, AtomicReference<@Nullable T>, Optional<T>> unique() {
        return Collector.of(
                AtomicReference::new,
                CollectorUtils::uniqueAccumulate,
                CollectorUtils::uniqueCombine,
                ref -> Optional.ofNullable(ref.get())
        );
    }

    /**
     * A collector that returns the single member of a stream (or null if not present), or throws a
     * {@link com.codepoetics.protonpack.collectors.NonUniqueValueException} if more
     * than one item is found. Null items are ignored.
     * @param <T> The type of the items in the stream.
     * @return The collector.
     */
    public static <T> Collector<@Nullable T, AtomicReference<@Nullable T>, @Nullable T> uniqueNullable() {
        return Collector.of(
                AtomicReference::new,
                CollectorUtils::uniqueAccumulate,
                CollectorUtils::uniqueCombine,
                AtomicReference::get
        );
    }

    private static <T> void uniqueAccumulate(AtomicReference<@Nullable T> a, @Nullable T t) {
        if (t == null) {
            return;
        }
        if (!a.compareAndSet(null, t)) {
            throw new NonUniqueValueException(a.get(), t);
        }
    }

    private static <T> AtomicReference<@Nullable T> uniqueCombine(AtomicReference<@Nullable T> a1, AtomicReference<@Nullable T> a2) {
        uniqueAccumulate(a1, a2.get());
        return a1;
    }

    /**
     * A combiner for all the cases when you don't intend to reduce/collect on a parallel stream.
     * Will throw an {@link java.lang.UnsupportedOperationException} if it is ever called.
     * @param <T> The type of partial result you don't intend to combine.
     * @return A combiner that throws an exception instead of combining.
     */
    public static <T extends @Nullable Object> BinaryOperator<T> noCombiner() {
        return (t1, t2) -> {
            throw new UnsupportedOperationException("No combiner supplied for merging parallel results");
        };
    }
}
