package com.codepoetics.protonpack;

import com.codepoetics.protonpack.functions.TriFunction;
import com.codepoetics.protonpack.selectors.ListSelector;

import java.util.*;
import java.util.function.*;
import java.util.stream.*;

import org.jspecify.annotations.Nullable;

/**
 * Utility class providing static methods for performing various operations on Streams.
 */
public final class StreamUtils {

    private StreamUtils() {

    }

    private static Runnable closerFor(Stream<?>... streams) {
        return closerFor(Arrays.asList(streams));
    }

    private static Runnable closerFor(List<? extends Stream<?>> streams) {
        return () -> {
            List<Exception> exceptions = new ArrayList<>();
            for (Stream<?> stream : streams) {
                try {
                    stream.close();
                } catch (Exception e) {
                    exceptions.add(e);
                }
            }
            exceptions.stream().reduce((e1, e2) -> {
                  e1.addSuppressed(e2);
                  return e1;
                }).ifPresent(combined -> {
              throw new RuntimeException(combined);
              });
        };
    }

    /**
     * Constructs an infinite (although in practice bounded by Long.MAX_VALUE) stream of longs 0, 1, 2, 3...
     * for use as indices.
     * @return A stream of longs.
     */
    public static LongStream indices() {
        return LongStream.iterate(0L, l -> l + 1);
    }

    /**
     * Zip the source stream together with the stream of indices() to provide a stream of indexed values.
     * @param source  The source stream.
     * @param <T> The type over which the source stream streams.
     * @return A stream of indexed values.
     */
    public static <T extends @Nullable Object> Stream<Indexed<T>> zipWithIndex(Stream<T> source) {
        Objects.requireNonNull(source, "source must not be null");
        return zip(indices().mapToObj(Long::valueOf), source, Indexed::index);
    }

    /**
     * Zip together the "left" and "right" streams until either runs out of values.
     * Each pair of values is combined into a single value using the supplied combiner function.
     * @param lefts The "left" stream to zip.
     * @param rights The "right" stream to zip.
     * @param combiner The function to combine "left" and "right" values.
     * @param <L> The type over which the "left" stream streams.
     * @param <R> The type over which the "right" stream streams.
     * @param <O> The type created by the combiner out of pairs of "left" and "right" values, over which the resulting
     *           stream streams.
     * @return A stream of zipped values.
     */
    public static <L extends @Nullable Object, R extends @Nullable Object, O extends @Nullable Object> Stream<O> zip(Stream<L> lefts, Stream<R> rights, BiFunction<L, R, O> combiner) {
        Objects.requireNonNull(lefts, "lefts must not be null");
        Objects.requireNonNull(rights, "rights must not be null");
        Objects.requireNonNull(combiner, "combiner must not be null");
        return StreamSupport.stream(ZippingSpliterator.zipping(lefts.spliterator(), rights.spliterator(), combiner), false)
                .onClose(closerFor(lefts, rights));
    }

    /**
     * Zip together the "left", "middle" and "right" streams until any stream runs out of values.
     * Each triple of values is combined into a single value using the supplied combiner function.
     * @param lefts The "left" stream to zip.
     * @param middles The "middle" stream to zip.
     * @param rights The "right" stream to zip.
     * @param combiner The function to combine "left", "middle" and "right" values.
     * @param <L> The type over which the "left" stream streams.
     * @param <M> The type over which the "middle" stream streams.
     * @param <R> The type over which the "right" stream streams.
     * @param <O> The type created by the combiner out of triples of "left", "middle" and "right" values, over which the resulting
     *           stream streams.
     * @return A stream of zipped values.
     */
    public static <L extends @Nullable Object, M extends @Nullable Object, R extends @Nullable Object, O extends @Nullable Object> Stream<O> zip(Stream<L> lefts, Stream<M> middles, Stream<R> rights, TriFunction<L, M, R, O> combiner) {
        Objects.requireNonNull(lefts, "lefts must not be null");
        Objects.requireNonNull(middles, "middles must not be null");
        Objects.requireNonNull(rights, "rights must not be null");
        Objects.requireNonNull(combiner, "combiner must not be null");
        return StreamSupport.stream(TriZippingSpliterator.zipping(
                lefts.spliterator(),
                middles.spliterator(),
                rights.spliterator(),
                combiner), false)
                .onClose(closerFor(lefts, middles, rights));
    }

    /**
     * Zip together a list of streams until one of them runs out of values.
     * Each tuple of values is combined into a single value using the supplied combiner function.
     * @param streams The streams to zip.
     * @param combiner The function to combine the values.
     * @param <T> The type over which the streams stream.
     * @param <O> The type created by the combiner out of groups of values, over
     * which the resulting stream streams.
     * @return A stream of zipped values.
     */
    public static <T extends @Nullable Object, O extends @Nullable Object> Stream<O> zip(List<Stream<T>> streams, Function<List<T>, O> combiner) {
        Objects.requireNonNull(streams, "streams must not be null");
        Objects.requireNonNull(combiner, "combiner must not be null");
        List<Spliterator<T>> spliterators = streams.stream().map(Stream::spliterator).collect(Collectors.toList());
        return StreamSupport.stream(ListZippingSpliterator.zipping(spliterators, combiner), false)
                .onClose(closerFor(streams));
    }

    @SuppressWarnings("unchecked")
    private static <T> Spliterator<T>[] spliterators(Stream<Stream<T>> streams) {
        return (Spliterator<T>[]) streams.map(BaseStream::spliterator).toArray(Spliterator[]::new);
    }

    @SuppressWarnings("unchecked")
    private static <T> Spliterator<? extends T>[] wideSpliterators(Stream<? extends Stream<? extends T>> streams) {
        return (Spliterator<? extends T>[]) streams.map(BaseStream::spliterator).toArray(Spliterator[]::new);
    }

    /**
     * Construct a stream which takes values from the source stream for as long as they meet the supplied condition, and stops
     * as soon as a value is encountered which does not meet the condition.
     * @param source The source stream.
     * @param condition The condition to apply to elements of the source stream.
     * @param <T> The type over which the stream streams.
     * @return A condition-bounded stream.
     */
    public static <T extends @Nullable Object> Stream<T> takeWhile(Stream<T> source, Predicate<T> condition) {
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(condition, "condition must not be null");
        return StreamSupport.stream(TakeWhileSpliterator.over(source.spliterator(), condition), false)
                .onClose(source::close);
    }

    /**
     * Construct a stream which takes values from the source stream for as long as they meet the supplied condition,
     * then also takes the first value which does not meet it, and stops.
     * @param source The source stream.
     * @param condition The condition to apply to elements of the source stream.
     * @param <T> The type over which the stream streams.
     * @return A condition-bounded stream.
     */
    public static <T extends @Nullable Object> Stream<T> takeWhileInclusive(Stream<T> source, Predicate<T> condition) {
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(condition, "condition must not be null");
        return StreamSupport.stream(TakeWhileSpliterator.overInclusive(source.spliterator(), condition), false)
                .onClose(source::close);
    }

    /**
     * Construct a stream which takes values from the source stream until one of them meets the supplied condition,
     * and then stops.
     * @param source The source stream.
     * @param condition The condition to apply to elements of the source stream.
     * @param <T> The type over which the stream streams.
     * @return A condition-bounded stream.
     */
    public static <T extends @Nullable Object> Stream<T> takeUntil(Stream<T> source, Predicate<T> condition) {
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(condition, "condition must not be null");
        return takeWhile(source, condition.negate());
    }

    /**
     * Construct a stream which takes values from the source stream until one of them meets the supplied condition,
     * then also takes that value, and stops.
     * @param source The source stream.
     * @param condition The condition to apply to elements of the source stream.
     * @param <T> The type over which the stream streams.
     * @return A condition-bounded stream.
     */
    public static <T extends @Nullable Object> Stream<T> takeUntilInclusive(Stream<T> source, Predicate<T> condition) {
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(condition, "condition must not be null");
        return takeWhileInclusive(source, condition.negate());
    }

    /**
     * Construct a stream which skips values from the source stream for as long as they meet the supplied condition,
     * then streams every remaining value as soon as the first value is found which does not meet the condition.
     * @param source The source stream.
     * @param condition The condition to apply to elements of the source stream.
     * @param <T> The type over which the stream streams.
     * @return An element-skipping stream.
     */
    public static <T extends @Nullable Object> Stream<T> skipWhile(Stream<T> source, Predicate<T> condition) {
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(condition, "condition must not be null");
        return StreamSupport.stream(SkipUntilSpliterator.over(source.spliterator(), condition.negate()), false)
                .onClose(source::close);
    }

    /**
     * Construct a stream which skips values from the source stream for as long as they meet the supplied condition,
     * also skips the first value which does not meet it, then streams every remaining value.
     * @param source The source stream.
     * @param condition The condition to apply to elements of the source stream.
     * @param <T> The type over which the stream streams.
     * @return An element-skipping stream.
     */
    public static <T extends @Nullable Object> Stream<T> skipWhileInclusive(Stream<T> source, Predicate<T> condition) {
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(condition, "condition must not be null");
        return StreamSupport.stream(SkipUntilSpliterator.overInclusive(source.spliterator(), condition.negate()), false)
                .onClose(source::close);
    }

    /**
     * Construct a stream which skips values from the source stream for as long as they do not meet the supplied condition,
     * then streams every remaining value as soon as the first value is found which does meet the condition.
     * @param source The source stream.
     * @param condition The condition to apply to elements of the source stream.
     * @param <T> The type over which the stream streams.
     * @return An element-skipping stream.
     */
    public static <T extends @Nullable Object> Stream<T> skipUntil(Stream<T> source, Predicate<T> condition) {
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(condition, "condition must not be null");
        return StreamSupport.stream(SkipUntilSpliterator.over(source.spliterator(), condition), false)
                .onClose(source::close);
    }

    /**
     * Construct a stream which skips values from the source stream until one of them meets the supplied condition,
     * also skips that value, then streams every remaining value.
     * @param source The source stream.
     * @param condition The condition to apply to elements of the source stream.
     * @param <T> The type over which the stream streams.
     * @return An element-skipping stream.
     */
    public static <T extends @Nullable Object> Stream<T> skipUntilInclusive(Stream<T> source, Predicate<T> condition) {
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(condition, "condition must not be null");
        return StreamSupport.stream(SkipUntilSpliterator.overInclusive(source.spliterator(), condition), false)
                .onClose(source::close);
    }

    /**
     * Construct a stream which takes the seed value and applies the generator to create the next value, feeding each
     * new value back into the generator to create subsequent values. If the generator returns Optional.empty(), then
     * the stream has no more values.
     * @param seed The seed value.
     * @param generator The generator to use to create new values.
     * @param <T> The type over which the stream streams.
     * @return An unfolding stream.
     */
    public static <T> Stream<T> unfold(T seed, Function<T, Optional<T>> generator) {
        Objects.requireNonNull(seed, "seed must not be null");
        Objects.requireNonNull(generator, "generator must not be null");
        return StreamSupport.stream(UnfoldSpliterator.over(seed, generator), false);
    }

    /**
     * Constructs a stream of sliding windows over the source stream: lists of {@code windowSize} consecutive items,
     * each window starting one item after the one before. Items at the end of the stream that cannot fill a window
     * are dropped, so a stream shorter than the window size gives no windows.
     *
     * @param source The source stream
     * @param windowSize The window size; must be positive
     * @param <T> The type over which to stream
     * @return A stream of lists representing the windows
     */
    public static <T extends @Nullable Object> Stream<List<T>> windowed(Stream<T> source, int windowSize){
        Objects.requireNonNull(source, "source must not be null");
        return windowed(source, windowSize, 1);
    }

    /**
     * Constructs a windowed stream where each element is a list of the window size
     * and the skip is the offset from the start of each window.
     *
     * For example, a skip of size 1 is a traditional window a la ([1, 2, 3], [2, 3, 4] ...).
     *
     * A skip of size 2 for a window of size 3 would look like
     * ([1, 2, 3], [3, 4, 5], ...)
     *
     * Every window has exactly {@code windowSize} items: items at the end of the stream that cannot fill a window
     * are dropped. For example, a stream [1, 2, 3] with a size 2 and skip 2 will result in ([1, 2]).
     *
     * @param source The input stream
     * @param windowSize The window size; must be positive
     * @param skip The skip amount between windows; must be positive
     * @param <T> The type over which to stream
     * @return A stream of lists representing the windows
     */
    public static <T extends @Nullable Object> Stream<List<T>> windowed(Stream<T> source, int windowSize, int skip){
        Objects.requireNonNull(source, "source must not be null");
        return windowed(source, windowSize, skip, false);
    }

    /**
     * Constructs a windowed stream where each element is a list of the window size
     * and the skip is the offset from the start of each window.
     *
     * For example, a skip of size 1 is a traditional window a la ([1, 2, 3], [2, 3, 4] ...).
     *
     * A skip of size 2 for a window of size 3 would look like
     * ([1, 2, 3], [3, 4, 5], ...)
     *
     * If {@code allowLesserSize} is true, windows carry on past the end of the stream, shrinking until no items are
     * left: [1, 2, 3] with a size 2 and skip 1 gives ([1, 2], [2, 3], [3]). Otherwise items at the end of the stream
     * that cannot fill a window are dropped.
     *
     * @param source The input stream
     * @param windowSize The window size; must be positive
     * @param skip The skip amount between windows; must be positive
     * @param allowLesserSize Whether windows at the end of the stream may hold fewer than {@code windowSize} items
     * @param <T> The type over which to stream
     * @return A stream of lists representing the windows
     */
    public static <T extends @Nullable Object> Stream<List<T>> windowed(Stream<T> source, int windowSize, int skip, boolean allowLesserSize){
        Objects.requireNonNull(source, "source must not be null");
        return StreamSupport.stream(WindowedSpliterator.over(source.spliterator(), windowSize, skip, allowLesserSize), false)
                .onClose(source::close);
    }

    /**
     * Constructs a stream of runs of equal consecutive elements, compared by their natural ordering. Given a stream
     * of [1, 1, 2, 3, 4, 4] you will get a stream of ([1, 1], [2], [3], [4, 4]).
     *
     * @param source The input stream
     * @param <T> The type over which to stream
     * @return A stream of lists of grouped runs
     */
    public static <T extends Comparable<T>> Stream<List<T>> groupRuns(Stream<T> source){
        Objects.requireNonNull(source, "source must not be null");
        return groupRuns(source, Comparable::compareTo);
    }

    /**
     * Constructs a stream of runs of consecutive elements that the comparator finds equal. With natural ordering, a
     * stream of [1, 1, 2, 3, 4, 4] gives a stream of ([1, 1], [2], [3], [4, 4]).
     *
     * @param source The input stream
     * @param comparator The comparator used to decide whether neighbouring elements belong to the same run
     * @param <T> The type over which to stream
     * @return A stream of lists of grouped runs
     */
    public static <T> Stream<List<T>> groupRuns(Stream<T> source, Comparator<T> comparator){
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(comparator, "comparator must not be null");
        return StreamSupport.stream(new GroupRunsSpliterator<>(source.spliterator(), comparator), false)
                .onClose(source::close);
    }

    /**
     * Construct a stream which interleaves the supplied streams, picking items using the supplied selector function.
     *
     * The selector function will be passed an array containing one value from each stream, or null if that stream
     * has no more values, and must return the integer index of the value to accept. That value will become part of the
     * interleaved stream, and the source stream at that index will advance to the next value.
     *
     * See the {@link com.codepoetics.protonpack.selectors.Selectors} class for ready-made selectors for round-robin and sorted
     * item selection.
     * <p>
     * The array passed to the selector is an {@code Object[]}, whatever {@code T} is, and the same array is passed
     * on every call, updated in place. A selector written as a lambda or class for a particular element type, such as
     * {@code StreamUtils.<String>interleave(options -> options[0] == null ? 1 : 0, a, b)}, takes a {@code String[]},
     * and so fails with {@link ClassCastException} when the stream is consumed. The selectors made by
     * {@link com.codepoetics.protonpack.selectors.Selectors} work, as they are written inside generic methods. For any
     * other selector, use {@link #interleaveBy(com.codepoetics.protonpack.selectors.ListSelector, Stream[])},
     * whose selector is given a list.
     * <p>
     * The index returned by the selector is not checked: an index out of range fails with
     * {@link ArrayIndexOutOfBoundsException}, and the index of a stream that has run out puts a null into the
     * interleaved stream.
     * @param selector The selector function to use.
     * @param streams The streams to interleave.
     * @param <T> The type over which the interleaved streams stream.
     * @return An interleaved stream.
     * @see #interleaveBy(com.codepoetics.protonpack.selectors.ListSelector, Stream[])
     */
    @SafeVarargs
    public static <T> Stream<T> interleave(Function<@Nullable T[], Integer> selector, Stream<T>... streams) {
        Objects.requireNonNull(selector, "selector must not be null");
        Objects.requireNonNull(streams, "streams must not be null");
        Spliterator<T>[] spliterators = spliterators(Stream.of(streams));
        return StreamSupport.stream(InterleavingSpliterator.interleaving(spliterators, selector), false)
                .onClose(closerFor(streams));
    }

    /**
     * Construct a stream which interleaves the supplied streams, picking items using the supplied selector function.
     *
     * The selector function will be passed an array containing one value from each stream, or null if that stream
     * has no more values, and must return the integer index of the value to accept. That value will become part of the
     * interleaved stream, and the source stream at that index will advance to the next value.
     *
     * See the {@link com.codepoetics.protonpack.selectors.Selectors} class for ready-made selectors for round-robin and sorted
     * item selection.
     * <p>
     * The array passed to the selector is an {@code Object[]}, whatever {@code T} is, and the same array is passed
     * on every call, updated in place. A selector written as a lambda or class for a particular element type, such as
     * {@code StreamUtils.<String>interleave(options -> options[0] == null ? 1 : 0, a, b)}, takes a {@code String[]},
     * and so fails with {@link ClassCastException} when the stream is consumed. The selectors made by
     * {@link com.codepoetics.protonpack.selectors.Selectors} work, as they are written inside generic methods. For any
     * other selector, use {@link #interleaveBy(com.codepoetics.protonpack.selectors.ListSelector, List)},
     * whose selector is given a list.
     * <p>
     * The index returned by the selector is not checked: an index out of range fails with
     * {@link ArrayIndexOutOfBoundsException}, and the index of a stream that has run out puts a null into the
     * interleaved stream.
     * @param selector The selector function to use.
     * @param streams The streams to interleave.
     * @param <T> The type over which the interleaved streams stream.
     * @return An interleaved stream.
     * @see #interleaveBy(com.codepoetics.protonpack.selectors.ListSelector, List)
     */
    public static <T> Stream<T> interleave(Function<@Nullable T[], Integer> selector, List<Stream<T>> streams) {
        Objects.requireNonNull(selector, "selector must not be null");
        Objects.requireNonNull(streams, "streams must not be null");
        Spliterator<T>[] spliterators = spliterators(streams.stream());
        return StreamSupport.stream(InterleavingSpliterator.interleaving(spliterators, selector), false)
                .onClose(closerFor(streams));
    }

    /**
     * Construct a stream which interleaves the supplied streams, picking items using the supplied selector.
     * <p>
     * Each time an item is needed, the selector is given a list holding the next item of each stream, in the order
     * the streams were given, with null for each stream that has no more items, and returns the index of the item to
     * take. That item becomes the next item of the interleaved stream, and the stream it came from advances to its
     * next item. The interleaved stream ends when every stream has run out; the selector is only called while at
     * least one item is available.
     * <p>
     * The list given to the selector is an unmodifiable snapshot, a new one for each call, so the selector may keep
     * it. Unlike the array given to {@link #interleave(Function, Stream[])}, it can be used by a selector written
     * as a lambda for a particular element type:
     * <pre>{@code
     * Stream<String> interleaved = StreamUtils.interleaveBy(options -> options.get(0) == null ? 1 : 0, a, b);
     * }</pre>
     * The selectors made by {@link com.codepoetics.protonpack.selectors.Selectors}, for round-robin and sorted item
     * selection, can be used here too.
     * <p>
     * A stream holding a null item is treated as having run out at that item. If the selector returns an index that
     * is out of range, the interleaved stream fails with {@link IndexOutOfBoundsException}; if it returns the index
     * of a stream that has run out, it fails with {@link IllegalStateException}. Closing the interleaved stream
     * closes every source stream. The interleaved stream is sequential, and ordered if every source stream is.
     * @param selector The selector to use.
     * @param streams The streams to interleave.
     * @param <T> The type over which the interleaved streams stream.
     * @return An interleaved stream.
     */
    @SafeVarargs
    public static <T> Stream<T> interleaveBy(ListSelector<? super T> selector, Stream<? extends T>... streams) {
        Objects.requireNonNull(selector, "selector must not be null");
        Objects.requireNonNull(streams, "streams must not be null");
        Spliterator<? extends T>[] spliterators = wideSpliterators(Stream.of(streams));
        return StreamSupport.stream(InterleavingSpliterator.interleavingBy(spliterators, selector), false)
                .onClose(closerFor(streams));
    }

    /**
     * Construct a stream which interleaves the supplied streams, picking items using the supplied selector.
     * <p>
     * Each time an item is needed, the selector is given a list holding the next item of each stream, in the order
     * of {@code streams}, with null for each stream that has no more items, and returns the index of the item to
     * take. That item becomes the next item of the interleaved stream, and the stream it came from advances to its
     * next item. The interleaved stream ends when every stream has run out; the selector is only called while at
     * least one item is available.
     * <p>
     * The list given to the selector is an unmodifiable snapshot, a new one for each call, so the selector may keep
     * it. Unlike the array given to {@link #interleave(Function, List)}, it can be used by a selector written as a
     * lambda for a particular element type. The selectors made by
     * {@link com.codepoetics.protonpack.selectors.Selectors}, for round-robin and sorted item selection, can be used
     * here too.
     * <p>
     * A stream holding a null item is treated as having run out at that item. If the selector returns an index that
     * is out of range, the interleaved stream fails with {@link IndexOutOfBoundsException}; if it returns the index
     * of a stream that has run out, it fails with {@link IllegalStateException}. Closing the interleaved stream
     * closes every source stream. The interleaved stream is sequential, and ordered if every source stream is.
     * @param selector The selector to use.
     * @param streams The streams to interleave.
     * @param <T> The type over which the interleaved streams stream.
     * @return An interleaved stream.
     */
    public static <T> Stream<T> interleaveBy(ListSelector<? super T> selector, List<? extends Stream<? extends T>> streams) {
        Objects.requireNonNull(selector, "selector must not be null");
        Objects.requireNonNull(streams, "streams must not be null");
        Spliterator<? extends T>[] spliterators = wideSpliterators(streams.stream());
        return StreamSupport.stream(InterleavingSpliterator.interleavingBy(spliterators, selector), false)
                .onClose(closerFor(streams));
    }

    /**
     * Construct a stream which merges together values from the supplied streams, somewhat in the manner of the
     * stream constructed by {@link com.codepoetics.protonpack.StreamUtils#zip(java.util.stream.Stream, java.util.stream.Stream, java.util.function.BiFunction)},
     * but for an arbitrary number of streams and using a merger to merge the values from multiple streams
     * into an accumulator.
     *
     * Each step takes the next value from every stream that still has one and merges them, in stream order, into a
     * new accumulator. The merged stream ends when every source stream has run out.
     *
     * @param unitSupplier Supplies the initial "zero" or "unit" value for the accumulator.
     * @param merger Merges each item from the collection of values taken from the source streams into the accumulator value.
     * @param streams The streams to merge.
     * @param <T> The type over which the merged streams stream.
     * @param <O> The type of the accumulator, over which the constructed stream streams.
     * @return A merging stream.
     */
    @SafeVarargs
    public static <T extends @Nullable Object, O extends @Nullable Object> Stream<O> merge(Supplier<O> unitSupplier, BiFunction<O, T, O> merger, Stream<T>...streams) {
        Objects.requireNonNull(unitSupplier, "unitSupplier must not be null");
        Objects.requireNonNull(merger, "merger must not be null");
        Objects.requireNonNull(streams, "streams must not be null");
        Spliterator<T>[] spliterators = spliterators(Stream.of(streams));
        return StreamSupport.stream(MergingSpliterator.merging(spliterators, unitSupplier, merger), false)
                .onClose(closerFor(streams));
    }

    /**
     * Construct a stream which merges together values from the supplied streams into lists of values, somewhat in the manner of the
     * stream constructed by {@link com.codepoetics.protonpack.StreamUtils#zip(java.util.stream.Stream, java.util.stream.Stream, java.util.function.BiFunction)},
     * but for an arbitrary number of streams.
     *
     * Each list holds the next value from every stream that still has one, in stream order. The merged stream ends
     * when every source stream has run out.
     *
     * @param streams The streams to merge.
     * @param <T> The type over which the merged streams stream.
     * @return A merging stream of lists of T.
     */
    @SafeVarargs
    public static <T extends @Nullable Object> Stream<List<T>> mergeToList(Stream<T>...streams) {
        Objects.requireNonNull(streams, "streams must not be null");
        return merge(ArrayList::new, (l, x) -> {
            l.add(x);
            return l;
        }, streams);
    }

    /**
     * Filter with the condition negated. Will throw away any members of the source stream that match the condition.
     *
     * @param source The source stream.
     * @param predicate The filter condition.
     * @param <T> The type over which the stream streams.
     * @return A rejecting stream.
     */
    public static <T extends @Nullable Object> Stream<T> reject(Stream<T> source, Predicate<? super T> predicate) {
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(predicate, "predicate must not be null");
        return source.filter(predicate.negate());
    }

    /**
     * Aggregates consecutive items from the source stream into lists. Each item joins the current list if the
     * predicate, applied to the item before it and the item itself, is true; otherwise it starts a new list.
     * Can be seen as a streaming alternative to Collectors.groupingBy when the source stream is sorted by key.
     * @param source The source stream.
     * @param predicate Tests whether an item (second argument) belongs in the same list as the item before it (first argument).
     * @param <T> The type over which the stream streams.
     * @return A stream of lists of consecutive items.
     */
    public static <T extends @Nullable Object> Stream<List<T>> aggregate(Stream<T> source, BiPredicate<T, T> predicate) {
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(predicate, "predicate must not be null");
        return StreamSupport.stream(new AggregatingSpliterator<>(source.spliterator(),
            (a, e) -> a.isEmpty() || predicate.test(a.get(a.size() - 1), e)), false)
                .onClose(source::close);
    }

    /**
     * Aggregates items from the source stream into lists of a fixed size. The last list may be shorter.
     * @param source The source stream.
     * @param size The number of items in each list.
     * @param <T> The type over which the stream streams.
     * @return A stream of lists of {@code size} items, except that the last may be shorter.
     * @throws IllegalArgumentException if size is not positive.
     */
    public static <T extends @Nullable Object> Stream<List<T>> aggregate(Stream<T> source, int size) {
        Objects.requireNonNull(source, "source must not be null");
        if (size <= 0) throw new IllegalArgumentException("Positive size expected, was: "+size);
        return StreamSupport.stream(new AggregatingSpliterator<>(source.spliterator(), (a, e) -> a.size() < size), false)
                .onClose(source::close);
    }

    /**
     * Aggregates consecutive items from the source stream into lists. Like
     * {@link #aggregate(Stream, BiPredicate)}, but the predicate sees the whole list so far rather than only its last
     * item: each item joins the current list if the predicate, applied to that list and the item, is true; otherwise
     * it starts a new list.
     * @param source The source stream.
     * @param predicate Tests whether an item (second argument) belongs in the list built so far (first argument).
     * @param <T> The type over which the stream streams.
     * @return A stream of lists of consecutive items.
     */
    public static <T extends @Nullable Object> Stream<List<T>> aggregateOnListCondition(Stream<T> source, BiPredicate<List<T>, T> predicate) {
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(predicate, "predicate must not be null");
        return StreamSupport.stream(new AggregatingSpliterator<>(source.spliterator(), predicate), false)
                .onClose(source::close);
    }

    /**
     * Converts nulls into an empty stream, and non-null values into a stream with one element.
     * @param nullable The nullable value to convert.
     * @param <T> The type of the value.
     * @return A stream of zero or one values.
     * @deprecated use {@link StreamUtils#ofSingleNullable(Object)}
     */
    @Deprecated
    public static <T> Stream<T> streamNullable(@Nullable T nullable) {
        return ofSingleNullable(nullable);
    }

    // can't be named ofNullable() due to overloading difficulty with erasure of generic type
    /**
     * Converts nulls into an empty stream, and non-null values into a stream with one element.
     * @param nullable The nullable value to convert.
     * @param <T> The type of the value.
     * @return A stream of zero or one values.
     */
    public static <T> Stream<T> ofSingleNullable(@Nullable T nullable) {
        return null == nullable ? Stream.empty() : Stream.of(nullable);
    }

    /**
     * Converts an Optional value to a stream of 0..1 values
     * @param optional source optional value
     * @param <T> The type of the optional value
     * @return Stream of a single item of type T or an empty stream
     */
    public static <T> Stream<T> stream(Optional<T> optional) {
        Objects.requireNonNull(optional, "optional must not be null");
        return optional.map(Stream::of).orElseGet(Stream::empty);
    }

    /**
     * Converts an Iterable into a Stream.
     * @param iterable The iterable to stream.
     * @param <T> The type of the iterable
     * @return Stream of the values returned by the iterable
     */
    public static <T extends @Nullable Object> Stream<T> stream(Iterable<T> iterable) {
        Objects.requireNonNull(iterable, "iterable must not be null");
        return StreamSupport.stream(iterable.spliterator(), false);
    }

    /**
     * Converts a nullable Iterable into a Stream.
     * @param iterable The iterable to stream.
     * @param <T> The type of the iterable
     * @return Stream of the values returned by the iterable, or an empty stream if the iterable is null
     */
    public static <T extends @Nullable Object> Stream<T> ofNullable(@Nullable Iterable<T> iterable) {
        return null == iterable ? Stream.empty() : stream(iterable);
    }

    /**
     * Converts nullable int array into an empty stream, and non-null array into a stream.
     * @param nullable The nullable array to convert.
     * @return A stream of zero or more values.
     */
    public static IntStream ofNullable(int @Nullable [] nullable) {
        return null == nullable ? IntStream.empty() : Arrays.stream(nullable);
    }

    /**
     * Converts nullable long array into an empty stream, and non-null array into a stream.
     * @param nullable The nullable array to convert.
     * @return A stream of zero or more values.
     */
    public static LongStream ofNullable(long @Nullable [] nullable) {
        return null == nullable ? LongStream.empty() : Arrays.stream(nullable);
    }

    /**
     * Converts nullable double array into an empty stream, and non-null array into a stream.
     * @param nullable The nullable array to convert.
     * @return A stream of zero or more values.
     */
    public static DoubleStream ofNullable(double @Nullable [] nullable) {
        return null == nullable ? DoubleStream.empty() : Arrays.stream(nullable);
    }

    /**
     * Converts nullable array into an empty stream, and non-null array into a stream.
     * @param nullable The nullable array to convert.
     * @param <T> The type of the value.
     * @return A stream of zero or more values.
     */
    public static <T extends @Nullable Object> Stream<T> ofNullable(T @Nullable [] nullable) {
        return null == nullable ? Stream.empty() : Stream.of(nullable);
    }

    /**
     * Cycles through a set of items indefinitely.
     * @param items The items to cycle through; there must be at least one.
     * @param <T> The type of the items.
     * @return An infinite stream cycling through the supplied items.
     */
    @SafeVarargs
    public static <T extends @Nullable Object> Stream<T> cycle(T... items) {
        Objects.requireNonNull(items, "items must not be null");
        return IntStream.iterate(0, i -> i == items.length - 1 ? 0 : i + 1).mapToObj(i -> items[i]);
    }

}
