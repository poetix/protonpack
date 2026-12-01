package com.codepoetics.protonpack.stateful;

import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Finds the last item in the leading run of items that meet a condition, as used by
 * {@link Statefully#findLastMatching(java.util.stream.Stream, Predicate)}. It outputs that item (if any) once it sees an
 * item that does not meet the condition, which is a terminal state, or when it is finished.
 * <p>
 * Its state supplies the match found so far, or is null once a non-matching item has been seen.
 * @param <T> The type of the items.
 */
public final class LastMatchingFinderStateMachine<T> implements StateMachine<Supplier<Stream<T>>, T, T> {

  private final Predicate<T> condition;

  LastMatchingFinderStateMachine(Predicate<T> condition) {
    this.condition = condition;
  }

  @Override
  public Transition<Supplier<Stream<T>>, T> apply(Supplier<Stream<T>> state, T item) {
    return condition.test(item)
        ? Transition.to(() -> Stream.of(item))
        : Transition.to(null, state.get());
  }

  @Override
  public boolean isTerminal(Supplier<Stream<T>> state) {
    return state == null;
  }

  @Override
  public Stream<T> finish(Supplier<Stream<T>> finalState) {
    return finalState.get();
  }

  @Override
  public Supplier<Stream<T>> getInitialState() {
    return Stream::empty;
  }
}
