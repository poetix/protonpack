package com.codepoetics.protonpack.stateful;

import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Ready-made state machines, for use with {@link Statefully} or a {@link StateMachineRunner}.
 */
public final class StateMachines {

  private StateMachines() {
  }

  /**
   * Creates a machine that finds the last item in the leading run of items that meet a condition.
   * @param condition The condition.
   * @param <T> The type of the items.
   * @return The state machine.
   * @see Statefully#findLastMatching(Stream, Predicate)
   */
  public static <T> LastMatchingFinderStateMachine<T> lastMatchingFinder(Predicate<T> condition) {
    return new LastMatchingFinderStateMachine<>(condition);
  }

  /**
   * Creates a machine that applies a reducer to sliding windows over its inputs. It has no output for the first
   * {@code size - 1} inputs, then outputs the reducer's result for the window ending at each input.
   * @param size The number of items in each window.
   * @param reducer The function applied to a stream of each window's items, in order.
   * @param <T> The type of the items.
   * @param <R> The type of the reducer's result.
   * @return The state machine.
   */
  public static <T, R> WindowingStateMachine<T, R> windowingStateMachine(int size, Function<Stream<T>, R> reducer) {
    return new WindowingStateMachine<>(size, reducer);
  }

  /**
   * Creates a machine that outputs every input unchanged and reaches a terminal state once every item of the subset has
   * been seen.
   * @param subset The items to look for. The machine works on a copy.
   * @param <T> The type of the items.
   * @return The state machine.
   */
  public static <T> SubsetCheckingStateMachine<T> checkingSubset(Set<T> subset) {
    return new SubsetCheckingStateMachine<>(subset);
  }

  /**
   * Creates a machine that calls an action with each input and reaches a terminal state as soon as the action returns
   * false. It has no outputs.
   * @param action The action to call; returns whether to carry on.
   * @param <T> The type of the items.
   * @return The state machine.
   */
  public static <T> TerminatingActionStateMachine<T> terminatingForEach(Function<T, Boolean> action) {
    return new TerminatingActionStateMachine<>(action);
  }

  /**
   * Creates a machine that outputs each input tagged with the state after it. The state is updated by applying the
   * transition function to the current state and each input.
   * The same initial state object is used for every run, so it should be immutable; otherwise use
   * {@link #tagging(Supplier, BiFunction)}.
   * @param initialState The state to start from.
   * @param stateTransitionFunction Computes the next state from the current state and an input.
   * @param <S> The type of the states.
   * @param <T> The type of the inputs.
   * @return The state machine.
   */
  public static <S, T> TaggingStateMachine<S, T> tagging(S initialState, BiFunction<S, T, S> stateTransitionFunction) {
    return tagging(initialState, stateTransitionFunction, s -> false);
  }

  /**
   * Creates a machine that outputs each input tagged with the state after it. The state is updated by applying the
   * transition function to the current state and each input. The machine stops at the first state for which {@code isTerminal} is true.
   * The same initial state object is used for every run, so it should be immutable; otherwise use
   * {@link #tagging(Supplier, BiFunction, Predicate)}.
   * @param initialState The state to start from.
   * @param stateTransitionFunction Computes the next state from the current state and an input.
   * @param isTerminal Tests whether a state is terminal.
   * @param <S> The type of the states.
   * @param <T> The type of the inputs.
   * @return The state machine.
   */
  public static <S, T> TaggingStateMachine<S, T> tagging(S initialState, BiFunction<S, T, S> stateTransitionFunction, Predicate<S> isTerminal) {
    return StateMachines.<S, T>tagging(() -> initialState, stateTransitionFunction, isTerminal);
  }

  /**
   * Creates a machine that outputs each input tagged with the state after it. The state is updated by applying the
   * transition function to the current state and each input.
   * @param initialStateSupplier Supplies the initial state for each run.
   * @param stateTransitionFunction Computes the next state from the current state and an input.
   * @param <S> The type of the states.
   * @param <T> The type of the inputs.
   * @return The state machine.
   */
  public static <S, T> TaggingStateMachine<S, T> tagging(Supplier<S> initialStateSupplier, BiFunction<S, T, S> stateTransitionFunction) {
    return tagging(initialStateSupplier, stateTransitionFunction, s -> false);
  }

  /**
   * Creates a machine that outputs each input tagged with the state after it. The state is updated by applying the
   * transition function to the current state and each input. The machine stops at the first state for which {@code isTerminal} is true.
   * @param initialStateSupplier Supplies the initial state for each run.
   * @param stateTransitionFunction Computes the next state from the current state and an input.
   * @param isTerminal Tests whether a state is terminal.
   * @param <S> The type of the states.
   * @param <T> The type of the inputs.
   * @return The state machine.
   */
  public static <S, T> TaggingStateMachine<S, T> tagging(Supplier<S> initialStateSupplier, BiFunction<S, T, S> stateTransitionFunction, Predicate<S> isTerminal) {
    return new TaggingStateMachine<>(initialStateSupplier, stateTransitionFunction, isTerminal);
  }

}
