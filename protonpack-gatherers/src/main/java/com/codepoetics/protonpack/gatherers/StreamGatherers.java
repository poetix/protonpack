package com.codepoetics.protonpack.gatherers;

import com.codepoetics.protonpack.Indexed;
import com.codepoetics.protonpack.stateful.StateMachine;
import com.codepoetics.protonpack.stateful.Transition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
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
 * A gatherer can also draw on a second source while it runs: {@code zipWith} pairs the stream's elements
 * with those of another stream or iterable, as {@code StreamUtils.zip} does.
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
}
