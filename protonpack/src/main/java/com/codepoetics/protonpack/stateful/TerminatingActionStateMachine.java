package com.codepoetics.protonpack.stateful;

import java.util.Objects;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

/**
 * Calls an action with each input and reaches a terminal state as soon as the action returns false. Its state is
 * whether every call so far returned true. See {@link StateMachines#terminatingForEach(Function)}.
 * @param <T> The type of the inputs.
 */
public final class TerminatingActionStateMachine<T extends @Nullable Object> implements StateMachine<Boolean, T, Void> {

    private final Function<? super T, Boolean> action;

    TerminatingActionStateMachine(Function<? super T, Boolean> action) {
        this.action = action;
    }

    @Override
    public Transition<Boolean, Void> apply(Boolean shouldContinue, T item) {
        Objects.requireNonNull(shouldContinue, "shouldContinue must not be null");
        return Transition.to(shouldContinue && action.apply(item));
    }

    @Override
    public boolean isTerminal(Boolean state) {
        Objects.requireNonNull(state, "state must not be null");
        return !state;
    }

    @Override
    public Boolean getInitialState() {
        return true;
    }
}
