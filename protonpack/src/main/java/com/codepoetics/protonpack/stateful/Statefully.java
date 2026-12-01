package com.codepoetics.protonpack.stateful;

import com.codepoetics.protonpack.Indexed;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import org.jspecify.annotations.Nullable;

/**
 * Runs {@link StateMachine}s over streams.
 * <p>
 * A machine receives each item in turn and moves to a new state, emitting zero or more outputs. Processing stops as soon
 * as the machine reaches a terminal state. If the input runs out first, the machine's final outputs follow.
 */
public final class Statefully {

    /**
     * Not needed: this class has only static methods.
     * @deprecated Kept for binary compatibility with protonpack 1.x; there is no reason to create an instance.
     */
    @Deprecated
    public Statefully() {
    }

    /**
     * Runs the machine over the input until it reaches a terminal state or the input runs out, discarding its outputs.
     * @param input The input stream.
     * @param stateMachine The machine to run.
     * @param <S> The type of the machine's states.
     * @param <I> The type of the inputs.
     * @param <O> The type of the outputs.
     * @return The machine's state at the end.
     */
    public static <S extends @Nullable Object, I extends @Nullable Object, O extends @Nullable Object> S traverse(Stream<? extends I> input, StateMachine<S, ? super I, ? extends O> stateMachine) {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(stateMachine, "stateMachine must not be null");
        StatefulSpliterator<S, I, O> spliterator = StatefulSpliterator.over(input, stateMachine);
        StreamSupport.stream(spliterator, false).onClose(input::close).forEach(outputs -> { });
        return spliterator.getState();
    }

    /**
     * Runs the machine lazily over the input, giving a stream of its outputs. Input stops being read once the machine
     * reaches a terminal state; if the input runs out first, the machine's final outputs follow. Closing the returned
     * stream closes the input.
     * @param input The input stream.
     * @param stateMachine The machine to run.
     * @param <S> The type of the machine's states.
     * @param <I> The type of the inputs.
     * @param <O> The type of the outputs.
     * @return The stream of outputs.
     */
    public static <S extends @Nullable Object, I extends @Nullable Object, O extends @Nullable Object> Stream<O> transform(Stream<? extends I> input, StateMachine<S, ? super I, ? extends O> stateMachine) {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(stateMachine, "stateMachine must not be null");
        StatefulSpliterator<S, I, O> spliterator = StatefulSpliterator.over(input, stateMachine);
        return StreamSupport.stream(spliterator, false).<O>flatMap(s -> s).onClose(input::close);
    }

    /**
     * Tests whether the machine reaches a terminal state while processing the input.
     * @param input The input stream.
     * @param stateMachine The machine to run.
     * @param <S> The type of the machine's states.
     * @param <I> The type of the inputs.
     * @param <O> The type of the outputs.
     * @return True if the machine reached a terminal state, false if the input ran out first.
     */
    public static <S extends @Nullable Object, I extends @Nullable Object, O extends @Nullable Object> boolean terminates(Stream<? extends I> input, StateMachine<S, ? super I, ? extends O> stateMachine) {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(stateMachine, "stateMachine must not be null");
        return stateMachine.isTerminal(traverse(input, stateMachine));
    }

    /**
     * Applies a reducer to each sliding window of {@code size} consecutive items: [a, b, c, d] with size 3 gives
     * reducer([a, b, c]), then reducer([b, c, d]). Fewer than {@code size} items give no results.
     * @param input The input stream.
     * @param size The number of items in each window.
     * @param reducer The function applied to a stream of each window's items, in order.
     * @param <T> The type of the items.
     * @param <R> The type of the reducer's result.
     * @return The stream of results, one per window.
     * @throws IllegalArgumentException if {@code size} is not positive
     */
    public static <T extends @Nullable Object, R extends @Nullable Object> Stream<R> window(Stream<? extends T> input, int size, Function<? super Stream<T>, ? extends R> reducer) {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(reducer, "reducer must not be null");
        return Statefully.transform(input, StateMachines.windowingStateMachine(size, reducer));
    }

    /**
     * Pairs each item with its position in the stream, counting from zero.
     * @param input The input stream.
     * @param <T> The type of the items.
     * @return The stream of indexed items.
     * @deprecated Use {@link com.codepoetics.protonpack.StreamUtils#zipWithIndex(Stream)}, which gives the same
     * result.
     */
    @Deprecated(since = "2.0")
    public static <T extends @Nullable Object> Stream<Indexed<T>> index(Stream<? extends T> input) {
        Objects.requireNonNull(input, "input must not be null");
        return Statefully.transform(
                input,
                StateMachine.create(() -> 0L, (index, item) -> Transition.to(index + 1, Indexed.index(index, item)))
        );
    }

    /**
     * Tags each item with the state after it. The state starts as {@code initialState} and is updated by applying
     * {@code stateFunction} to the current state and each item.
     * @param input The input stream.
     * @param initialState The state to start from.
     * @param stateFunction Computes the next state from the current state and an item.
     * @param <S> The type of the states.
     * @param <T> The type of the items.
     * @return The stream of tagged items.
     */
    public static <S extends @Nullable Object, T extends @Nullable Object> Stream<TaggedValue<S, T>> tagging(Stream<? extends T> input, S initialState, BiFunction<? super S, ? super T, ? extends S> stateFunction) {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(stateFunction, "stateFunction must not be null");
        return tagging(input, initialState, stateFunction, s -> false);
    }

    /**
     * Tags each item with the state after it, stopping after the first item that leads to a terminal state. The state
     * starts as {@code initialState} and is updated by applying {@code stateFunction} to the current state and each item.
     * @param input The input stream.
     * @param initialState The state to start from.
     * @param stateFunction Computes the next state from the current state and an item.
     * @param isTerminal Tests whether a state is terminal.
     * @param <S> The type of the states.
     * @param <T> The type of the items.
     * @return The stream of tagged items.
     */
    public static <S extends @Nullable Object, T extends @Nullable Object> Stream<TaggedValue<S, T>> tagging(Stream<? extends T> input, S initialState, BiFunction<? super S, ? super T, ? extends S> stateFunction, Predicate<? super S> isTerminal) {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(stateFunction, "stateFunction must not be null");
        Objects.requireNonNull(isTerminal, "isTerminal must not be null");
        return Statefully.transform(input, StateMachines.tagging(initialState, stateFunction, isTerminal));
    }

    /**
     * Finds the last item in the leading run of items that meet the condition: the item just before the first one that
     * does not. For example, with the condition {@code i < 7}, [3, 5, 6, 7, 2] gives 6.
     * @param input The input stream.
     * @param condition The condition.
     * @param <T> The type of the items.
     * @return The last item of the leading matching run, or empty if the first item does not match or the input is empty.
     */
    public static <T> Optional<T> findLastMatching(Stream<? extends T> input, Predicate<? super T> condition) {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(condition, "condition must not be null");
        return Statefully.transform(input, StateMachines.<T>lastMatchingFinder(condition)).findFirst();
    }

    /**
     * Calls the action with each item until it returns false.
     * @param input The input stream.
     * @param action The action to call; returns whether to carry on.
     * @param <T> The type of the items.
     * @return True if the action never returned false.
     */
    public static <T extends @Nullable Object> boolean terminatingForEach(Stream<? extends T> input, Function<? super T, Boolean> action) {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(action, "action must not be null");
        return Statefully.traverse(input, StateMachines.terminatingForEach(action));
    }

    /**
     * Tests whether every one of the given items appears in the input. Stops reading the input once all have been found.
     * @param input The input stream.
     * @param items The items to look for.
     * @param <T> The type of the items.
     * @return True if every item was found.
     */
    @SafeVarargs
    public static <T extends @Nullable Object> boolean includesItems(Stream<? extends T> input, T... items) {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(items, "items must not be null");
        return includesItems(input, Stream.of(items).collect(Collectors.toSet()));
    }

    /**
     * Tests whether every item of the subset appears in the input. Stops reading the input once all have been found.
     * @param input The input stream.
     * @param subset The items to look for.
     * @param <T> The type of the items.
     * @return True if every item was found.
     */
    public static <T extends @Nullable Object> boolean includesItems(Stream<? extends T> input, Set<? extends T> subset) {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(subset, "subset must not be null");
        return Statefully.terminates(input, StateMachines.checkingSubset(subset));
    }

}
