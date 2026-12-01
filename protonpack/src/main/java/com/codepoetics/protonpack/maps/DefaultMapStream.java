/*
 * Author:              Alexis Cartier <alexcrt>
 * Date :               24 déc. 2014
 */

package com.codepoetics.protonpack.maps;

import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Optional;
import java.util.Spliterator;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BinaryOperator;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;
import java.util.stream.Collector;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * Default implementation of a {@code MapStream<K, V>}.
 */
final class DefaultMapStream<K extends @Nullable Object, V extends @Nullable Object> implements MapStream<K, V> {

    private final Stream<Entry<K, V>> delegate;

    DefaultMapStream(Stream<Entry<K, V>> stream) {
        delegate = stream;
    }

    @Override
    public Iterator<Entry<K, V>> iterator() {
        return delegate.iterator();
    }

    @Override
    public Spliterator<Entry<K, V>> spliterator() {
        return delegate.spliterator();
    }

    @Override
    public boolean isParallel() {
        return delegate.isParallel();
    }

    @Override
    public MapStream<K, V> sequential() {
        return new DefaultMapStream<>(delegate.sequential());
    }

    @Override
    public MapStream<K, V> parallel() {
        return new DefaultMapStream<>(delegate.parallel());
    }

    @Override
    public MapStream<K, V> unordered() {
        return new DefaultMapStream<>(delegate.unordered());
    }

    @Override
    public MapStream<K, V> onClose(Runnable closeHandler) {
        Objects.requireNonNull(closeHandler, "closeHandler must not be null");
        return new DefaultMapStream<>(delegate.onClose(closeHandler));
    }

    @Override
    public void close() {
        delegate.close();
    }

    @Override
    public MapStream<K, V> filter(Predicate<? super Entry<K, V>> predicate) {
        Objects.requireNonNull(predicate, "predicate must not be null");
        return new DefaultMapStream<>(delegate.filter(predicate));
    }

    @Override
    public <R extends @Nullable Object> Stream<R> map(Function<? super Entry<K, V>, ? extends R> mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        return delegate.map(mapper);
    }

    @Override
    public IntStream mapToInt(ToIntFunction<? super Entry<K, V>> mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        return delegate.mapToInt(mapper);
    }

    @Override
    public LongStream mapToLong(ToLongFunction<? super Entry<K, V>> mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        return delegate.mapToLong(mapper);
    }

    @Override
    public DoubleStream mapToDouble(ToDoubleFunction<? super Entry<K, V>> mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        return delegate.mapToDouble(mapper);
    }

    @Override
    public <R extends @Nullable Object> Stream<R> flatMap(
            Function<? super Entry<K, V>, ? extends Stream<? extends R>> mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        return delegate.flatMap(mapper);
    }

    @Override
    public IntStream flatMapToInt(
            Function<? super Entry<K, V>, ? extends IntStream> mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        return delegate.flatMapToInt(mapper);
    }

    @Override
    public LongStream flatMapToLong(
            Function<? super Entry<K, V>, ? extends LongStream> mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        return delegate.flatMapToLong(mapper);
    }

    @Override
    public DoubleStream flatMapToDouble(
            Function<? super Entry<K, V>, ? extends DoubleStream> mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        return delegate.flatMapToDouble(mapper);
    }

    @Override
    public MapStream<K, V> distinct() {
        return new DefaultMapStream<>(delegate.distinct());
    }

    @Override
    public MapStream<K, V> sorted() {
        return new DefaultMapStream<>(delegate.sorted());
    }

    @Override
    public MapStream<K, V> sorted(Comparator<? super Entry<K, V>> comparator) {
        Objects.requireNonNull(comparator, "comparator must not be null");
        return new DefaultMapStream<>(delegate.sorted(comparator));
    }

    @Override
    public MapStream<K, V> peek(Consumer<? super Entry<K, V>> action) {
        Objects.requireNonNull(action, "action must not be null");
        return new DefaultMapStream<>(delegate.peek(action));
    }

    @Override
    public MapStream<K, V> limit(long maxSize) {
        return new DefaultMapStream<>(delegate.limit(maxSize));
    }

    @Override
    public MapStream<K, V> skip(long n) {
        return new DefaultMapStream<>(delegate.skip(n));
    }

    @Override
    public void forEach(Consumer<? super Entry<K, V>> action) {
        Objects.requireNonNull(action, "action must not be null");
        delegate.forEach(action);
    }

    @Override
    public void forEachOrdered(Consumer<? super Entry<K, V>> action) {
        Objects.requireNonNull(action, "action must not be null");
        delegate.forEachOrdered(action);
    }

    @Override
    public Object[] toArray() {
        return delegate.toArray();
    }

    @Override
    public <A> A[] toArray(IntFunction<A[]> generator) {
        Objects.requireNonNull(generator, "generator must not be null");
        return delegate.toArray(generator);
    }

    @Override
    public Entry<K, V> reduce(Entry<K, V> identity,
            BinaryOperator<Entry<K, V>> accumulator) {
        Objects.requireNonNull(identity, "identity must not be null");
        Objects.requireNonNull(accumulator, "accumulator must not be null");
        return delegate.reduce(identity, accumulator);
    }

    @Override
    public Optional<Entry<K, V>> reduce(BinaryOperator<Entry<K, V>> accumulator) {
        Objects.requireNonNull(accumulator, "accumulator must not be null");
        return delegate.reduce(accumulator);
    }

    @Override
    public <U extends @Nullable Object> U reduce(U identity,
            BiFunction<U, ? super Entry<K, V>, U> accumulator,
            BinaryOperator<U> combiner) {
        Objects.requireNonNull(accumulator, "accumulator must not be null");
        Objects.requireNonNull(combiner, "combiner must not be null");
        return delegate.reduce(identity, accumulator, combiner);
    }

    @Override
    public <R extends @Nullable Object> R collect(Supplier<R> supplier,
            BiConsumer<R, ? super Entry<K, V>> accumulator,
                    BiConsumer<R, R> combiner) {
        Objects.requireNonNull(supplier, "supplier must not be null");
        Objects.requireNonNull(accumulator, "accumulator must not be null");
        Objects.requireNonNull(combiner, "combiner must not be null");
        return delegate.collect(supplier, accumulator, combiner);
    }

    @Override
    public <R, A> R collect(Collector<? super Entry<K, V>, A, R> collector) {
        Objects.requireNonNull(collector, "collector must not be null");
        return delegate.collect(collector);
    }

    @Override
    public Optional<Entry<K, V>> min(Comparator<? super Entry<K, V>> comparator) {
        Objects.requireNonNull(comparator, "comparator must not be null");
        return delegate.min(comparator);
    }

    @Override
    public Optional<Entry<K, V>> max(Comparator<? super Entry<K, V>> comparator) {
        Objects.requireNonNull(comparator, "comparator must not be null");
        return delegate.max(comparator);
    }

    @Override
    public long count() {
        return delegate.count();
    }

    @Override
    public boolean anyMatch(Predicate<? super Entry<K, V>> predicate) {
        Objects.requireNonNull(predicate, "predicate must not be null");
        return delegate.anyMatch(predicate);
    }

    @Override
    public boolean allMatch(Predicate<? super Entry<K, V>> predicate) {
        Objects.requireNonNull(predicate, "predicate must not be null");
        return delegate.allMatch(predicate);
    }

    @Override
    public boolean noneMatch(Predicate<? super Entry<K, V>> predicate) {
        Objects.requireNonNull(predicate, "predicate must not be null");
        return delegate.noneMatch(predicate);
    }

    @Override
    public Optional<Entry<K, V>> findFirst() {
        return delegate.findFirst();
    }

    @Override
    public Optional<Entry<K, V>> findAny() {
        return delegate.findAny();
    }

    @Override
    public MapStream<K, V> takeWhile(Predicate<? super Entry<K, V>> predicate) {
        Objects.requireNonNull(predicate, "predicate must not be null");
        return new DefaultMapStream<>(delegate.takeWhile(predicate));
    }

    @Override
    public MapStream<K, V> dropWhile(Predicate<? super Entry<K, V>> predicate) {
        Objects.requireNonNull(predicate, "predicate must not be null");
        return new DefaultMapStream<>(delegate.dropWhile(predicate));
    }

    @Override
    public <R extends @Nullable Object> Stream<R> mapMulti(BiConsumer<? super Entry<K, V>, ? super Consumer<R>> mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        return delegate.mapMulti(mapper);
    }

    @Override
    public List<Entry<K, V>> toList() {
        return delegate.toList();
    }
}
