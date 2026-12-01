package com.codepoetics.protonpack;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.BinaryOperator;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collector;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * A source of Streams that can be repeatedly streamed.
 * @param <T> The type over which the streamable's streams stream.
 */
public interface Streamable<T extends @Nullable Object> extends Supplier<Stream<T>> {

    /**
     * Gets an empty streamable.
     * @param <T> The type of the values that aren't in the streamable's streams.
     * @return An empty streamable.
     */
    static <T extends @Nullable Object> Streamable<T> empty() {
        return Stream::empty;
    }

    /**
     * For converting method references to no-arg methods that return streams into streamable.
     * @param streamable Anything that can be cast to a Streamable.
     * @param <T> The type over which the streamable's streams stream.
     * @return The streamable.
     */
    static <T extends @Nullable Object> Streamable<T> of(Supplier<? extends Stream<T>> streamable) {
        Objects.requireNonNull(streamable, "streamable must not be null");
        return streamable::get;
    }

    /**
     * Create a streamable that produces streams over an array of items.
     * @param items The items that the streamable's streams will stream.
     * @param <T> The type of the values in the array.
     * @return The streamable.
     */
    @SafeVarargs
    static <T extends @Nullable Object> Streamable<T> of(T... items) {
        Objects.requireNonNull(items, "items must not be null");
        return () -> Stream.of(items);
    }

    /**
     * Create a streamable that produces streams over a collection of items.
     * @param collection The items that the streamable's streams will stream.
     * @param <T> The type of the values in the collection.
     * @return The streamable.
     */
    static <T extends @Nullable Object> Streamable<T> of(Collection<T> collection) {
        Objects.requireNonNull(collection, "collection must not be null");
        return collection::stream;
    }

    /**
     * Create a streamable that produces streams over an iterable of items. A null iterable gives empty streams.
     * @param iterable The items that the streamable's streams will stream.
     * @param <T> The type of the values in the iterable.
     * @return The streamable.
     */
    static <T extends @Nullable Object> Streamable<T> of(@Nullable Iterable<T> iterable) {
        return () -> StreamUtils.ofNullable(iterable);
    }

    /**
     * Create a streamable that produces streams of 0 or 1 elements over an optional value.
     * @param optional The optional item that the streamable's streams will stream.
     * @param <T> The type of the optional.
     * @return The streamable.
     */
    static <T> Streamable<T> of(Optional<T> optional) {
        Objects.requireNonNull(optional, "optional must not be null");
        return optional::stream;
    }

    /**
     * Concatenate a series of streamables together.
     * @param streamables The streamables to concatenate.
     * @param <T> The type of the streamables.
     * @return A streamable which streams over the concatenation of the streams produced by all the source streamables.
     */
    @SafeVarargs
    static <T extends @Nullable Object> Streamable<T> ofAll(Streamable<? extends T>... streamables) {
        Objects.requireNonNull(streamables, "streamables must not be null");
        return () -> Stream.of(streamables).flatMap(Streamable::stream);
    }

    /**
     * Synonym for "get"
     * @return A stream over the streamable
     */
    default Stream<T> stream() {
        return get();
    }

    /**
     * Concatenate this streamable with another streamable.
     * <p>Each call nests one {@link Stream#concat(Stream, Stream)} inside another, so a streamable built by many
     * thousands of chained {@code concat} calls can overflow the stack when it is streamed. To concatenate many
     * streamables, use {@link #ofAll(Streamable[])}.
     * @param streamable The streamable to concatenate.
     * @return A concatenated streamable, which streams over the concatenation of the streams produces by its source streamables.
     */
    default Streamable<T> concat(Streamable<? extends T> streamable) {
        Objects.requireNonNull(streamable, "streamable must not be null");
        return () -> Stream.concat(stream(), streamable.stream());
    }

    /**
     * Create a streamable that transforms the streams produced by this streamable with a stream transformer.
     * @param transformer The transformer to apply to this streamable's streams.
     * @param <T2> The type of the streams produced by the transformation.
     * @return A streamable which produces the transformed streams.
     */
    default <T2 extends @Nullable Object> Streamable<T2> transform(Function<? super Stream<T>, ? extends Stream<T2>> transformer) {
        Objects.requireNonNull(transformer, "transformer must not be null");
        return () -> transformer.apply(stream());
    }

    /**
     * Transform this streamable's streams with the supplied map.
     * @param f The map to apply.
     * @param <T2> The mapped-to type.
     * @return A streamable which produces the transformed streams.
     */
    default <T2 extends @Nullable Object> Streamable<T2> map(Function<? super T, ? extends T2> f) {
        Objects.requireNonNull(f, "f must not be null");
        return transform(s -> s.map(f));
    }

    /**
     * Transform this streamable's streams with the supplied flatmap.
     * @param f The flatmap to apply.
     * @param <T2> The flatmapped-to type.
     * @return A streamable which produces the transformed streams.
     */
    default <T2 extends @Nullable Object> Streamable<T2> flatMap(Function<? super T, ? extends Stream<? extends T2>> f) {
        Objects.requireNonNull(f, "f must not be null");
        return transform(s -> s.flatMap(f));
    }

    /**
     * Transform this streamable's streams with the supplied filter predicate.
     * @param predicate The filter predicate to apply.
     * @return A streamable which produces the transformed streams.
     */
    default Streamable<T> filter(Predicate<? super T> predicate) {
        Objects.requireNonNull(predicate, "predicate must not be null");
        return transform(s -> s.filter(predicate));
    }

    /**
     * Transform this streamable's streams with the supplied filter predicate, rejecting items which match the predicate.
     * @param predicate The filter predicate to apply.
     * @return A streamable which produces the transformed streams.
     */
    default Streamable<T> reject(Predicate<? super T> predicate) {
        Objects.requireNonNull(predicate, "predicate must not be null");
        return transform(s -> s.filter(predicate.negate()));
    }

    /**
     * Transform this streamable's streams by sorting them.
     * @param comparator The comparator to use in sorting.
     * @return A streamable which produces the transformed streams.
     */
    default Streamable<T> sorted(Comparator<? super T> comparator) {
        Objects.requireNonNull(comparator, "comparator must not be null");
        return () -> stream().sorted(comparator);
    }

    /**
     * Transform this streamable's streams by skipping elements
     * @param n The number of elements to skip
     * @return A streamable which produces the transformed streams.
     */
    default Streamable<T> skip(long n) {
        return () -> stream().skip(n);
    }

    /**
     * Transform this streamable's streams by limiting the number of elements they can contain.
     * @param n The number of elements to limit to.
     * @return A streamable which produces the transformed streams.
     */
    default Streamable<T> limit(long n) {
        return () -> stream().limit(n);
    }

    /**
     * Stream this streamable, and call forEach on the resulting stream with the supplied action.
     * @param action The action to apply to each stream element.
     */
    default void forEach(Consumer<? super T> action) {
        Objects.requireNonNull(action, "action must not be null");
        stream().forEach(action);
    }

    /**
     * Stream this streamable, and call forEach on the resulting stream in order with the supplied action.
     * @param action The action to apply to each stream element.
     */
    default void forEachOrdered(Consumer<? super T> action) {
        Objects.requireNonNull(action, "action must not be null");
        stream().forEachOrdered(action);
    }

    /**
     * Stream this streamable, and collect the stream with the supplied collector.
     * @param collector The collector to use to collect streamed values.
     * @param <O> The output type of the collector.
     * @return The collected result.
     */
    default <O extends @Nullable Object> O collect(Collector<? super T, ?, O> collector) {
        Objects.requireNonNull(collector, "collector must not be null");
        return stream().collect(collector);
    }

    /**
     * Stream this streamable, and collect the stream to a list.
     * @return The collected result.
     */
    default List<T> toList() {
        return collect(Collectors.toList());
    }

    /**
     * Stream this streamable, and collect the stream to a set.
     * @return The collected result.
     */
    default Set<T> toSet() {
        return collect(Collectors.toSet());
    }

    /**
     * Stream this streamable, and collect the stream to a map, extracting keys with the supplied index function.
     * @param indexFunction The function to use to extract keys from the streamed values.
     * @param <K> The type of the keys.
     * @return The collected result.
     * @throws IllegalStateException if two values have the same key.
     */
    default <K> Map<K, T> toMap(Function<? super T, ? extends K> indexFunction) {
        Objects.requireNonNull(indexFunction, "indexFunction must not be null");
        return collect(Collectors.toMap(indexFunction, Function.identity()));
    }

    /**
     * Stream this streamable, and collect the stream to a map, extracting keys and values with the supplied functions.
     * @param keyFunction The function to use to extract keys from the stream.
     * @param valueFunction The function to use to extract values from the stream.
     * @param <K> The type of the keys.
     * @param <V> The type of the values.
     * @return The collected result.
     * @throws IllegalStateException if two values have the same key.
     */
    default <K, V> Map<K, V> toMap(Function<? super T, ? extends K> keyFunction, Function<? super T, ? extends V> valueFunction) {
        Objects.requireNonNull(keyFunction, "keyFunction must not be null");
        Objects.requireNonNull(valueFunction, "valueFunction must not be null");
        return collect(Collectors.toMap(keyFunction, valueFunction));
    }

    /**
     * Stream this streamable, and collect the stream to an array.
     * @param arrayConstructor A function that will construct a new empty array of the required size.
     * @return The collected result.
     */
    default T[] toArray(IntFunction<T[]> arrayConstructor) {
        Objects.requireNonNull(arrayConstructor, "arrayConstructor must not be null");
        return stream().toArray(arrayConstructor);
    }

    /**
     * Stream this streamable, and collect the stream into a Seq with {@link Seq#of(Stream)}, which conses each item
     * onto an initially empty sequence. The sequence is therefore in the <em>reverse</em> of the stream's encounter
     * order: a streamable of 1, 2, 3 gives {@code (3,2,1)}. The stream is consumed sequentially, even if it is
     * parallel. {@link Seq#toSeq()} overrides this to return the sequence itself, unreversed.
     * @return The collected result.
     */
    default Seq<T> toSeq() {
        return Seq.of(stream());
    }

    /**
     * Stream and reduce the streamable, using the supplied identity, accumulator and combiner.
     * @param identity The identity to use when reducing.
     * @param accumulator The accumulator to use when reducing.
     * @param combiner The combiner to use when reducing.
     * @param <U> The type of the result.
     * @return The reduced result.
     */
    default <U extends @Nullable Object> U reduce(U identity, BiFunction<U, ? super T, U> accumulator, BinaryOperator<U> combiner) {
        Objects.requireNonNull(accumulator, "accumulator must not be null");
        Objects.requireNonNull(combiner, "combiner must not be null");
        return get().reduce(identity, accumulator, combiner);
    }

    /**
     * Stream and reduce the streamable, using the supplied accumulator.
     * @param accumulator The accumulator to use when reducing.
     * @return The reduced result.
     */
    default Optional<T> reduce(BinaryOperator<T> accumulator) {
        Objects.requireNonNull(accumulator, "accumulator must not be null");
        return get().reduce(accumulator);
    }

    /**
     * Stream and reduce the streamable, using the supplied identity and accumulator.
     * @param identity The identity to use when reducing.
     * @param accumulator The accumulator to use when reducing.
     * @return The reduced result.
     */
    default T reduce(T identity, BinaryOperator<T> accumulator) {
        Objects.requireNonNull(accumulator, "accumulator must not be null");
        return get().reduce(identity, accumulator);
    }

}
