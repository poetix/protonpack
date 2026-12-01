package com.codepoetics.protonpack.stateful;

import java.util.function.Function;

/**
 * Calls an action with each input and reaches a terminal state as soon as the action returns false. Its state is
 * whether every call so far returned true. See {@link StateMachines#terminatingForEach(Function)}.
 * @param <T> The type of the inputs.
 */
public final class TerminatingActionStateMachine<T> implements StateMachine<Boolean, T, Void> {

  private final Function<T, Boolean> action;

  TerminatingActionStateMachine(Function<T, Boolean> action) {
    this.action = action;
  }

  @Override
  public Transition<Boolean, Void> apply(Boolean shouldContinue, T item) {
    return Transition.to(shouldContinue && action.apply(item));
  }

  @Override
  public boolean isTerminal(Boolean state) {
    return !state;
  }

  @Override
  public Boolean getInitialState() {
    return true;
  }
}
