package com.codepoetics.protonpack.gatherers;

import com.codepoetics.protonpack.Indexed;
import com.codepoetics.protonpack.selectors.ListSelector;
import com.codepoetics.protonpack.stateful.StateMachine;
import com.codepoetics.protonpack.stateful.Transition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Gatherer;
import java.util.stream.Gatherer.Downstream;
import java.util.stream.Gatherer.Integrator;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * Protonpack's stream operations as {@link Gatherer}s, for use with {@link Stream#gather(Gatherer)}.
 * <p>
 * Where {@link com.codepoetics.protonpack.StreamUtils} wraps a whole stream, these slot into the middle of a
 * pipeline:
 * <pre>{@code
 * List<List<Integer>> runs = Stream.of(1, 1, 2, 3, 3)
 *     .gather(StreamGatherers.groupRuns())
 *     .toList(); // [[1, 1], [2], [3, 3]]
 * }</pre>
 * Each gatherer is sequential and keeps the semantics of the {@code StreamUtils} method of the same name,
 * with one exception: {@link #groupRuns(java.util.Comparator)} accepts null elements if its comparator does,
 * where {@code StreamUtils.groupRuns} rejects them.
 * For {@code takeWhile}, {@code skipWhile} and fixed-size {@code aggregate}, use
 * {@link Stream#takeWhile}, {@link Stream#dropWhile} and {@link java.util.stream.Gatherers#windowFixed}.
 * Lists emitted by these gatherers are unmodifiable and may contain nulls.
 * <p>
 * A gatherer can also draw on a second source while it runs, a stream or an iterable: {@code zipWith} pairs the
 * stream's elements with those of the other source, as {@code StreamUtils.zip} does; {@code mergeWith} and
 * {@code mergeToListWith} merge the two, as {@code StreamUtils.merge} and {@code mergeToList} do; and
 * {@code interleaveWith} interleaves them, as {@code StreamUtils.interleaveBy} does. In each, this stream takes the
 * place of the first source. To combine three or more sources, use the {@code StreamUtils} methods. When
 * downstream stops taking elements, {@code interleaveWith} has read one element fewer than
 * {@code StreamUtils.interleaveBy} would have; its output is the same.
 */
public final class StreamGatherers {

    private StreamGatherers() {
    }

    // ---------------------------------------------------------------- take / skip

    /**
     * Passes elements on while they meet the condition, then passes on the first element that does not, and stops.
     * @param condition The condition to test elements with.
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, T> takeWhileInclusive(Predicate<? super T> condition) {
        Objects.requireNonNull(condition, "condition must not be null");
        return Gatherer.ofSequential(Integrator.<Void, T, T>of(
                (_, element, downstream) -> downstream.push(element) && condition.test(element)));
    }

    /**
     * Passes elements on until one meets the condition, then stops without passing that element on.
     * @param condition The condition to test elements with.
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, T> takeUntil(Predicate<? super T> condition) {
        Objects.requireNonNull(condition, "condition must not be null");
        return Gatherer.ofSequential(Integrator.<Void, T, T>of(
                (_, element, downstream) -> !condition.test(element) && downstream.push(element)));
    }

    /**
     * Passes elements on until one meets the condition, passes that element on too, then stops.
     * @param condition The condition to test elements with.
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, T> takeUntilInclusive(Predicate<? super T> condition) {
        Objects.requireNonNull(condition, "condition must not be null");
        return Gatherer.ofSequential(Integrator.<Void, T, T>of(
                (_, element, downstream) -> downstream.push(element) && !condition.test(element)));
    }

    /**
     * Discards elements while they meet the condition, also discards the first element that does not, then
     * passes on every remaining element.
     * @param condition The condition to test elements with.
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, T> skipWhileInclusive(Predicate<? super T> condition) {
        Objects.requireNonNull(condition, "condition must not be null");
        return skipping(element -> !condition.test(element), true);
    }

    /**
     * Discards elements until one meets the condition, then passes on that element and every remaining element.
     * @param condition The condition to test elements with.
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, T> skipUntil(Predicate<? super T> condition) {
        Objects.requireNonNull(condition, "condition must not be null");
        return skipping(condition, false);
    }

    /**
     * Discards elements up to and including the first one that meets the condition, then passes on every
     * remaining element.
     * @param condition The condition to test elements with.
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, T> skipUntilInclusive(Predicate<? super T> condition) {
        Objects.requireNonNull(condition, "condition must not be null");
        return skipping(condition, true);
    }

    private static final class SkipState {
        private boolean skipping = true;
    }

    private static <T extends @Nullable Object> Gatherer<T, ?, T> skipping(Predicate<? super T> stopSkippingAt, boolean inclusive) {
        return Gatherer.ofSequential(
                SkipState::new,
                Integrator.<SkipState, T, T>ofGreedy((state, element, downstream) -> {
                    if (state.skipping) {
                        if (!stopSkippingAt.test(element)) {
                            return true;
                        }
                        state.skipping = false;
                        if (inclusive) {
                            return true;
                        }
                    }
                    return downstream.push(element);
                }));
    }

    // ---------------------------------------------------------------- windows

    /**
     * Sliding windows of the given size, moving one element at a time. Trailing elements that cannot fill a
     * window are dropped.
     * @param windowSize The number of elements in each window.
     * @param <T> The type of the elements.
     * @return The gatherer.
     * @throws IllegalArgumentException if windowSize is not positive.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, List<T>> windowed(int windowSize) {
        return windowed(windowSize, 1, false);
    }

    /**
     * Windows of the given size, each starting {@code skip} elements after the last. Trailing elements that
     * cannot fill a window are dropped.
     * @param windowSize The number of elements in each window.
     * @param skip The offset between the starts of consecutive windows.
     * @param <T> The type of the elements.
     * @return The gatherer.
     * @throws IllegalArgumentException if windowSize or skip is not positive.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, List<T>> windowed(int windowSize, int skip) {
        return windowed(windowSize, skip, false);
    }

    /**
     * Windows of the given size, each starting {@code skip} elements after the last. If
     * {@code allowLesserSize} is true, windows continue past the end of the stream, shrinking until no
     * elements remain; otherwise trailing elements that cannot fill a window are dropped.
     * @param windowSize The number of elements in each window.
     * @param skip The offset between the starts of consecutive windows.
     * @param allowLesserSize Whether to emit partly-filled windows at the end of the stream.
     * @param <T> The type of the elements.
     * @return The gatherer.
     * @throws IllegalArgumentException if windowSize or skip is not positive.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, List<T>> windowed(int windowSize, int skip, boolean allowLesserSize) {
        if (windowSize <= 0) {
            throw new IllegalArgumentException("Positive window size expected, was: " + windowSize);
        }
        if (skip <= 0) {
            throw new IllegalArgumentException("Positive skip expected, was: " + skip);
        }

        final class Window {
            // Not an ArrayDeque: elements may be null.
            private final List<T> buffer = new ArrayList<>(windowSize);
            // Elements still to discard before the next window starts, when skip > windowSize.
            private int toDiscard;

            boolean emitAndAdvance(Downstream<? super List<T>> downstream) {
                boolean more = downstream.push(Collections.unmodifiableList(new ArrayList<>(buffer)));
                int removable = Math.min(skip, buffer.size());
                buffer.subList(0, removable).clear();
                toDiscard = skip - removable;
                return more;
            }
        }

        return Gatherer.ofSequential(
                Window::new,
                Integrator.<Window, T, List<T>>ofGreedy((window, element, downstream) -> {
                    if (window.toDiscard > 0) {
                        window.toDiscard--;
                        return true;
                    }
                    window.buffer.add(element);
                    return window.buffer.size() < windowSize || window.emitAndAdvance(downstream);
                }),
                (window, downstream) -> {
                    if (allowLesserSize) {
                        while (!window.buffer.isEmpty() && window.emitAndAdvance(downstream)) {
                            // keep emitting shrinking windows
                        }
                    }
                });
    }

    // ---------------------------------------------------------------- aggregation

    /**
     * Gathers consecutive elements into lists, starting a new list whenever the predicate, applied to the
     * previous element and the current one, is false.
     * @param sameGroup Whether the current element (second argument) belongs with the previous one (first).
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, List<T>> aggregate(BiPredicate<? super T, ? super T> sameGroup) {
        Objects.requireNonNull(sameGroup, "sameGroup must not be null");
        return aggregateOnListCondition((group, element) -> sameGroup.test(group.getLast(), element));
    }

    /**
     * Gathers consecutive elements into lists, starting a new list whenever the predicate, applied to the
     * list so far and the current element, is false.
     * @param sameGroup Whether the current element (second argument) belongs in the list so far (first).
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, List<T>> aggregateOnListCondition(BiPredicate<? super List<T>, ? super T> sameGroup) {
        Objects.requireNonNull(sameGroup, "sameGroup must not be null");

        final class Group {
            private List<T> current = new ArrayList<>();

            boolean flush(Downstream<? super List<T>> downstream) {
                List<T> completed = Collections.unmodifiableList(current);
                current = new ArrayList<>();
                return downstream.push(completed);
            }
        }

        return Gatherer.ofSequential(
                Group::new,
                Integrator.<Group, T, List<T>>ofGreedy((group, element, downstream) -> {
                    boolean more = true;
                    if (!group.current.isEmpty()
                            && !sameGroup.test(Collections.unmodifiableList(group.current), element)) {
                        more = group.flush(downstream);
                    }
                    group.current.add(element);
                    return more;
                }),
                (group, downstream) -> {
                    if (!group.current.isEmpty()) {
                        group.flush(downstream);
                    }
                });
    }

    /**
     * Gathers runs of equal consecutive elements into lists, using their natural order to compare them.
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T extends Comparable<? super T>> Gatherer<T, ?, List<T>> groupRuns() {
        return groupRuns(Comparator.naturalOrder());
    }

    /**
     * Gathers runs of consecutive elements that the comparator finds equal into lists.
     * @param comparator The comparator used to compare each element with the one before.
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, List<T>> groupRuns(Comparator<? super T> comparator) {
        Objects.requireNonNull(comparator, "comparator must not be null");
        return aggregate((previous, current) -> comparator.compare(current, previous) == 0);
    }

    // ---------------------------------------------------------------- indexing and state machines

    /**
     * Pairs each element with its position in the stream, counting from zero.
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, Indexed<T>> zipWithIndex() {
        final class Counter {
            private long next;
        }
        return Gatherer.ofSequential(
                Counter::new,
                Integrator.<Counter, T, Indexed<T>>ofGreedy(
                        (counter, element, downstream) -> downstream.push(Indexed.index(counter.next++, element))));
    }

    /**
     * Runs each element through a state machine, passing on its outputs, as
     * {@link com.codepoetics.protonpack.stateful.Statefully#transform} does. Stops as soon as the machine
     * reaches a terminal state; if the stream ends first, passes on the machine's final outputs.
     * @param stateMachine The state machine to run.
     * @param <S> The type of the machine's states.
     * @param <I> The type of the inputs.
     * @param <O> The type of the outputs.
     * @return The gatherer.
     */
    public static <S extends @Nullable Object, I extends @Nullable Object, O extends @Nullable Object> Gatherer<I, ?, O> stateful(StateMachine<S, ? super I, ? extends O> stateMachine) {
        Objects.requireNonNull(stateMachine, "stateMachine must not be null");

        final class Machine {
            private S state = stateMachine.getInitialState();

            boolean isTerminal() {
                return stateMachine.isTerminal(state);
            }
        }

        return Gatherer.ofSequential(
                Machine::new,
                Integrator.<Machine, I, O>of((machine, input, downstream) -> {
                    if (machine.isTerminal()) {
                        return false;
                    }
                    Transition<S, ? extends O> transition = stateMachine.apply(machine.state, input);
                    machine.state = transition.newState();
                    return pushAll(transition.outputs(), downstream) && !machine.isTerminal();
                }),
                (machine, downstream) -> {
                    if (!machine.isTerminal()) {
                        pushAll(stateMachine.finish(machine.state), downstream);
                    }
                });
    }

    private static <O extends @Nullable Object> boolean pushAll(Stream<O> outputs, Downstream<? super O> downstream) {
        try (outputs) {
            return outputs.allMatch(downstream::push);
        }
    }

    // ---------------------------------------------------------------- zipping

    /**
     * Pairs each element with the next element of {@code other}, passing on what the combiner makes of each
     * pair, as {@link com.codepoetics.protonpack.StreamUtils#zip(Stream, Stream, BiFunction)} does with this
     * stream on the left. Stops as soon as either side runs out, so either side may be infinite.
     * <p>
     * An element of {@code other} is taken only once an element of this stream has arrived to pair it with,
     * so {@code other} is never read past the last pair. If {@code other} runs out first, the element of this
     * stream that found no partner has already been pulled, and is discarded.
     * <p>
     * The gatherer reads {@code other} itself, so it can be used for one stream evaluation only: a second
     * evaluation fails with the {@link IllegalStateException} that {@code other} throws when it is reused.
     * The gatherer cannot close {@code other}; if {@code other} holds resources, the caller must close it.
     * @param other The stream whose elements go on the right of each pair.
     * @param combiner The function that combines an element of this stream (first) and one of {@code other} (second).
     * @param <T> The type of the elements.
     * @param <U> The type of the elements of {@code other}.
     * @param <R> The type of the combined values.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object, U extends @Nullable Object, R extends @Nullable Object> Gatherer<T, ?, R> zipWith(
            Stream<U> other, BiFunction<? super T, ? super U, ? extends R> combiner) {
        Objects.requireNonNull(other, "other must not be null");
        Objects.requireNonNull(combiner, "combiner must not be null");
        return zipping(other::spliterator, combiner);
    }

    /**
     * Pairs each element with the next element of {@code other}, passing on what the combiner makes of each
     * pair, as {@link com.codepoetics.protonpack.StreamUtils#zip(Stream, Stream, BiFunction)} does with this
     * stream on the left. Stops as soon as either side runs out, so either side may be infinite.
     * <p>
     * An element of {@code other} is taken only once an element of this stream has arrived to pair it with,
     * so {@code other} is never read past the last pair. If {@code other} runs out first, the element of this
     * stream that found no partner has already been pulled, and is discarded.
     * <p>
     * Each stream evaluation calls {@code other.spliterator()} and reads {@code other} afresh from there, so the
     * gatherer can be reused if {@code other} can be traversed more than once, as a collection can. An
     * {@code Iterable} that can only be traversed once supports one evaluation only, as the {@code Stream}
     * overload does.
     * @param other The elements that go on the right of each pair.
     * @param combiner The function that combines an element of this stream (first) and one of {@code other} (second).
     * @param <T> The type of the elements.
     * @param <U> The type of the elements of {@code other}.
     * @param <R> The type of the combined values.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object, U extends @Nullable Object, R extends @Nullable Object> Gatherer<T, ?, R> zipWith(
            Iterable<U> other, BiFunction<? super T, ? super U, ? extends R> combiner) {
        Objects.requireNonNull(other, "other must not be null");
        Objects.requireNonNull(combiner, "combiner must not be null");
        return zipping(other::spliterator, combiner);
    }

    private static <T extends @Nullable Object, U extends @Nullable Object, R extends @Nullable Object> Gatherer<T, ?, R> zipping(
            Supplier<Spliterator<U>> others, BiFunction<? super T, ? super U, ? extends R> combiner) {

        final class Zipper {
            // A spliterator rather than an iterator: tryAdvance takes one element, where hasNext may read ahead.
            private final Spliterator<U> rights = others.get();
            private boolean more;

            boolean zip(T left, Downstream<? super R> downstream) {
                more = false;
                boolean hadRight = rights.tryAdvance(right -> more = downstream.push(combiner.apply(left, right)));
                return hadRight && more;
            }
        }

        return Gatherer.ofSequential(
                Zipper::new,
                Integrator.<Zipper, T, R>of((zipper, left, downstream) -> zipper.zip(left, downstream)));
    }

    // ---------------------------------------------------------------- merging

    /**
     * At each step, takes the next element of this stream and the next element of {@code other}, folds those that
     * are present into a fresh unit value, and passes the result on, as
     * {@link com.codepoetics.protonpack.StreamUtils#merge(Supplier, BiFunction, Stream[])} does with this stream
     * as the first source and {@code other} as the second. The element of this stream is folded in first. Ends when
     * both sides have run out: once this stream ends, the rest of {@code other} is merged on its own, one element per
     * step.
     * <p>
     * Elements are taken one step at a time, as {@code StreamUtils.merge} takes them: each element of this stream is
     * followed by one element of {@code other}, and then the unit is fetched and the fold made. Neither side is read
     * past the last step that downstream accepts, so either side may be infinite if something downstream, such as
     * {@link Stream#limit}, ends the pipeline. Elements may be null.
     * <p>
     * The gatherer reads {@code other} itself, so it can be used for one stream evaluation only: a second
     * evaluation fails with the {@link IllegalStateException} that {@code other} throws when it is reused.
     * The gatherer cannot close {@code other}; if {@code other} holds resources, the caller must close it.
     * @param other The stream whose elements are merged after those of this stream.
     * @param unitSupplier Supplies the initial value of each step's fold.
     * @param merger Folds an element (second argument) into the value so far (first).
     * @param <T> The type of the elements.
     * @param <O> The type of the merged values.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object, O extends @Nullable Object> Gatherer<T, ?, O> mergeWith(
            Stream<? extends T> other, Supplier<? extends O> unitSupplier, BiFunction<? super O, ? super T, ? extends O> merger) {
        Objects.requireNonNull(other, "other must not be null");
        Objects.requireNonNull(unitSupplier, "unitSupplier must not be null");
        Objects.requireNonNull(merger, "merger must not be null");
        return merging(other::spliterator, folding(unitSupplier, merger));
    }

    /**
     * At each step, takes the next element of this stream and the next element of {@code other}, folds those that
     * are present into a fresh unit value, and passes the result on, as
     * {@link com.codepoetics.protonpack.StreamUtils#merge(Supplier, BiFunction, Stream[])} does with this stream
     * as the first source and {@code other} as the second. The element of this stream is folded in first. Ends when
     * both sides have run out: once this stream ends, the rest of {@code other} is merged on its own, one element per
     * step.
     * <p>
     * Elements are taken one step at a time, as {@code StreamUtils.merge} takes them: each element of this stream is
     * followed by one element of {@code other}, and then the unit is fetched and the fold made. Neither side is read
     * past the last step that downstream accepts, so either side may be infinite if something downstream, such as
     * {@link Stream#limit}, ends the pipeline. Elements may be null.
     * <p>
     * Each stream evaluation calls {@code other.spliterator()} and reads {@code other} afresh from there, so the
     * gatherer can be reused if {@code other} can be traversed more than once, as a collection can. An
     * {@code Iterable} that can only be traversed once supports one evaluation only, as the {@code Stream}
     * overload does.
     * @param other The elements that are merged after those of this stream.
     * @param unitSupplier Supplies the initial value of each step's fold.
     * @param merger Folds an element (second argument) into the value so far (first).
     * @param <T> The type of the elements.
     * @param <O> The type of the merged values.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object, O extends @Nullable Object> Gatherer<T, ?, O> mergeWith(
            Iterable<? extends T> other, Supplier<? extends O> unitSupplier, BiFunction<? super O, ? super T, ? extends O> merger) {
        Objects.requireNonNull(other, "other must not be null");
        Objects.requireNonNull(unitSupplier, "unitSupplier must not be null");
        Objects.requireNonNull(merger, "merger must not be null");
        return merging(other::spliterator, folding(unitSupplier, merger));
    }

    /**
     * At each step, takes the next element of this stream and the next element of {@code other}, and passes on a
     * list of those that are present, this stream's first, as
     * {@link com.codepoetics.protonpack.StreamUtils#mergeToList(Stream[])} does with this stream as the first
     * source and {@code other} as the second. Ends when both sides have run out, so the lists after this stream
     * ends hold one element of {@code other} each.
     * <p>
     * Elements are taken one step at a time, and neither side is read past the last list that downstream accepts,
     * so either side may be infinite if something downstream, such as {@link Stream#limit}, ends the pipeline.
     * Elements may be null.
     * <p>
     * The gatherer reads {@code other} itself, so it can be used for one stream evaluation only: a second
     * evaluation fails with the {@link IllegalStateException} that {@code other} throws when it is reused.
     * The gatherer cannot close {@code other}; if {@code other} holds resources, the caller must close it.
     * @param other The stream whose elements go after those of this stream in each list.
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, List<T>> mergeToListWith(Stream<? extends T> other) {
        Objects.requireNonNull(other, "other must not be null");
        return merging(other::spliterator, Collections::unmodifiableList);
    }

    /**
     * At each step, takes the next element of this stream and the next element of {@code other}, and passes on a
     * list of those that are present, this stream's first, as
     * {@link com.codepoetics.protonpack.StreamUtils#mergeToList(Stream[])} does with this stream as the first
     * source and {@code other} as the second. Ends when both sides have run out, so the lists after this stream
     * ends hold one element of {@code other} each.
     * <p>
     * Elements are taken one step at a time, and neither side is read past the last list that downstream accepts,
     * so either side may be infinite if something downstream, such as {@link Stream#limit}, ends the pipeline.
     * Elements may be null.
     * <p>
     * Each stream evaluation calls {@code other.spliterator()} and reads {@code other} afresh from there, so the
     * gatherer can be reused if {@code other} can be traversed more than once, as a collection can. An
     * {@code Iterable} that can only be traversed once supports one evaluation only, as the {@code Stream}
     * overload does.
     * @param other The elements that go after those of this stream in each list.
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T extends @Nullable Object> Gatherer<T, ?, List<T>> mergeToListWith(Iterable<? extends T> other) {
        Objects.requireNonNull(other, "other must not be null");
        return merging(other::spliterator, Collections::unmodifiableList);
    }

    private static <T extends @Nullable Object, O extends @Nullable Object> Function<List<T>, O> folding(
            Supplier<? extends O> unitSupplier, BiFunction<? super O, ? super T, ? extends O> merger) {
        return mergeables -> {
            O merged = unitSupplier.get();
            for (T mergeable : mergeables) {
                merged = merger.apply(merged, mergeable);
            }
            return merged;
        };
    }

    /**
     * Merges this stream with {@code others}: {@code combine} is given a fresh list of the elements taken at
     * each step, this stream's first, as MergingSpliterator collects them.
     */
    private static <T extends @Nullable Object, O extends @Nullable Object> Gatherer<T, ?, O> merging(
            Supplier<? extends Spliterator<? extends T>> others, Function<List<T>, ? extends O> combine) {

        final class Merger {
            private final Spliterator<? extends T> rest = others.get();

            /** Adds the next element of {@code other}, if there is one, and passes on the combined step. */
            boolean step(List<T> mergeables, Downstream<? super O> downstream) {
                rest.tryAdvance(mergeables::add);
                return !mergeables.isEmpty() && downstream.push(combine.apply(mergeables));
            }
        }

        return Gatherer.ofSequential(
                Merger::new,
                Integrator.<Merger, T, O>ofGreedy((merger, element, downstream) -> {
                    List<T> mergeables = new ArrayList<>(2);
                    mergeables.add(element);
                    return merger.step(mergeables, downstream);
                }),
                (merger, downstream) -> {
                    // This stream has ended; merge what is left of other, unless downstream has stopped taking values.
                    while (!downstream.isRejecting() && merger.step(new ArrayList<>(1), downstream)) {
                        // one step per element of other
                    }
                });
    }

    // ---------------------------------------------------------------- interleaving

    /**
     * Interleaves this stream with {@code other}, as
     * {@link com.codepoetics.protonpack.StreamUtils#interleaveBy(ListSelector, Stream[])} does with this stream as
     * source 0 and {@code other} as source 1. The selector is given a two-element list holding the next element of
     * each side, with null for a side that has run out, and returns the index (0 or 1) of the element to pass on
     * next; that side then advances. The list is an unmodifiable snapshot, a new one for each call, so the selector
     * may keep it. The selector can be written as a lambda for the element type:
     * <pre>{@code
     * List<Integer> evensFirst = Stream.of(1, 3, 5)
     *     .gather(StreamGatherers.interleaveWith(List.of(2, 4), options -> options.get(1) != null ? 1 : 0))
     *     .toList(); // [2, 4, 1, 3, 5]
     * }</pre>
     * See {@link com.codepoetics.protonpack.selectors.Selectors} for ready-made selectors.
     * The selector sees the same lists, in the same order of calls, as it would in {@code StreamUtils.interleaveBy},
     * so a stateful selector such as {@code Selectors.roundRobin()} gives the same output. Ends when both sides have
     * run out: once this stream ends, the selector keeps choosing among what remains of {@code other}.
     * <p>
     * Elements must not be null. As in {@code StreamUtils.interleaveBy}, a null element is taken to mean that its
     * side has run out: it is not passed on, and nothing more is read from that side. If the selector returns an
     * index other than 0 or 1, the pipeline fails with {@link IndexOutOfBoundsException}; if it returns the index of
     * a side that has run out, it fails with {@link IllegalStateException}.
     * <p>
     * The first element of {@code other} is read when the first element of this stream arrives (or when this stream
     * turns out to be empty). After that, each side is read one element at a time, only when the element it last
     * supplied has been passed on, so either side may be infinite if something downstream, such as
     * {@link Stream#limit}, ends the pipeline. There is one difference from {@code StreamUtils.interleaveBy}: when
     * downstream stops taking elements, {@code StreamUtils.interleaveBy} has already read the next element from the
     * side that supplied the last one, where this gatherer does not read it.
     * <p>
     * The gatherer reads {@code other} itself, so it can be used for one stream evaluation only: a second
     * evaluation fails with the {@link IllegalStateException} that {@code other} throws when it is reused.
     * The gatherer cannot close {@code other}; if {@code other} holds resources, the caller must close it. Use a new
     * selector for each evaluation if the selector is stateful, as the ready-made ones are.
     * @param other The stream to interleave with this one.
     * @param selector Chooses the index of the element to pass on next.
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T> Gatherer<T, ?, T> interleaveWith(Stream<? extends T> other, ListSelector<? super T> selector) {
        Objects.requireNonNull(other, "other must not be null");
        Objects.requireNonNull(selector, "selector must not be null");
        return interleaving(other::spliterator, selector);
    }

    /**
     * Interleaves this stream with {@code other}, as
     * {@link com.codepoetics.protonpack.StreamUtils#interleaveBy(ListSelector, Stream[])} does with this stream as
     * source 0 and {@code other} as source 1. The selector is given a two-element list holding the next element of
     * each side, with null for a side that has run out, and returns the index (0 or 1) of the element to pass on
     * next; that side then advances. The list is an unmodifiable snapshot, a new one for each call, so the selector
     * may keep it. The selector can be written as a lambda for the element type:
     * <pre>{@code
     * List<Integer> evensFirst = Stream.of(1, 3, 5)
     *     .gather(StreamGatherers.interleaveWith(List.of(2, 4), options -> options.get(1) != null ? 1 : 0))
     *     .toList(); // [2, 4, 1, 3, 5]
     * }</pre>
     * See {@link com.codepoetics.protonpack.selectors.Selectors} for ready-made selectors.
     * The selector sees the same lists, in the same order of calls, as it would in {@code StreamUtils.interleaveBy},
     * so a stateful selector such as {@code Selectors.roundRobin()} gives the same output. Ends when both sides have
     * run out: once this stream ends, the selector keeps choosing among what remains of {@code other}.
     * <p>
     * Elements must not be null. As in {@code StreamUtils.interleaveBy}, a null element is taken to mean that its
     * side has run out: it is not passed on, and nothing more is read from that side. If the selector returns an
     * index other than 0 or 1, the pipeline fails with {@link IndexOutOfBoundsException}; if it returns the index of
     * a side that has run out, it fails with {@link IllegalStateException}.
     * <p>
     * The first element of {@code other} is read when the first element of this stream arrives (or when this stream
     * turns out to be empty). After that, each side is read one element at a time, only when the element it last
     * supplied has been passed on, so either side may be infinite if something downstream, such as
     * {@link Stream#limit}, ends the pipeline. There is one difference from {@code StreamUtils.interleaveBy}: when
     * downstream stops taking elements, {@code StreamUtils.interleaveBy} has already read the next element from the
     * side that supplied the last one, where this gatherer does not read it.
     * <p>
     * Each stream evaluation calls {@code other.spliterator()} and reads {@code other} afresh from there, so the
     * gatherer can be reused if {@code other} can be traversed more than once, as a collection can, and the selector
     * is stateless. The ready-made selectors are stateful, so a gatherer built with one supports one evaluation
     * only. An {@code Iterable} that can only be traversed once also supports one evaluation only, as the
     * {@code Stream} overload does.
     * @param other The elements to interleave with this stream.
     * @param selector Chooses the index of the element to pass on next.
     * @param <T> The type of the elements.
     * @return The gatherer.
     */
    public static <T> Gatherer<T, ?, T> interleaveWith(Iterable<? extends T> other, ListSelector<? super T> selector) {
        Objects.requireNonNull(other, "other must not be null");
        Objects.requireNonNull(selector, "selector must not be null");
        return interleaving(other::spliterator, selector);
    }

    private static <T> Gatherer<T, ?, T> interleaving(
            Supplier<? extends Spliterator<? extends T>> others, ListSelector<? super T> selector) {

        /*
         * Mirrors InterleavingSpliterator with this stream as source 0. That spliterator fills the buffer from every
         * source on its first call, then repeatedly selects, emits, and refills the selected slot. Here, slot 0 can
         * only be refilled by returning from the integrator and waiting for the next element (or for the finisher,
         * which marks slot 0 finished), so the integrator selects and emits until the selector takes slot 0.
         */
        final class Interleaver {
            private final Spliterator<? extends T> rest = others.get();
            @SuppressWarnings("unchecked")
            private final @Nullable T[] buffer = (@Nullable T[]) new Object[2];
            private boolean started;
            private boolean upstreamFinished;

            /** Reads the first element of other, once slot 0 has been filled (or found empty). */
            void start() {
                if (!started) {
                    started = true;
                    refillOther();
                }
            }

            private void refillOther() {
                if (!rest.tryAdvance(t -> buffer[1] = t)) {
                    buffer[1] = null;
                }
            }

            /**
             * Selects and passes on elements until the selector takes this stream's element (true, to wait for the
             * next one), both slots are finished (true), or downstream stops taking elements (false).
             */
            boolean emit(Downstream<? super T> downstream) {
                while (buffer[0] != null || buffer[1] != null) {
                    int selected = checkedSelect(selector, buffer[0], buffer[1]);
                    if (!downstream.push(buffer[selected])) {
                        return false;
                    }
                    if (selected == 1) {
                        refillOther();
                    } else if (!upstreamFinished) {
                        return true;
                    }
                    // Otherwise slot 0 is finished, and stays null as an exhausted source's slot does.
                }
                return true;
            }
        }

        return Gatherer.ofSequential(
                Interleaver::new,
                Integrator.<Interleaver, T, T>of((interleaver, element, downstream) -> {
                    interleaver.buffer[0] = element;
                    interleaver.start();
                    // A null element marks this stream as finished: stop reading it, and let the finisher go on.
                    return element != null && interleaver.emit(downstream);
                }),
                (interleaver, downstream) -> {
                    if (downstream.isRejecting()) {
                        return;
                    }
                    interleaver.buffer[0] = null;
                    interleaver.upstreamFinished = true;
                    interleaver.start();
                    interleaver.emit(downstream);
                });
    }

    /**
     * Gives the selector an unmodifiable snapshot of both sides, as {@code StreamUtils.interleaveBy} does, and
     * checks the index it returns in the same way. A {@code T} is a {@code U} for any supertype {@code U} of
     * {@code T}, so the snapshot can be typed for the selector without a cast.
     */
    private static <U> int checkedSelect(ListSelector<U> selector, @Nullable U first, @Nullable U second) {
        int selected = selector.select(Collections.<@Nullable U>unmodifiableList(Arrays.<@Nullable U>asList(first, second)));
        if (selected < 0 || selected > 1) {
            throw new IndexOutOfBoundsException("selector returned index " + selected + ", but there are 2 streams");
        }
        if ((selected == 0 ? first : second) == null) {
            throw new IllegalStateException("selector returned index " + selected
                    + ", but that stream has no more values");
        }
        return selected;
    }
}
