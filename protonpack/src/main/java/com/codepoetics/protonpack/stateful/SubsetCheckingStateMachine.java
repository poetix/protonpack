package com.codepoetics.protonpack.stateful;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

import org.jspecify.annotations.Nullable;

/**
 * Outputs every input unchanged and reaches a terminal state once every item of a subset has been seen. Its state is
 * the set of items not yet seen. See {@link StateMachines#checkingSubset(java.util.Set)}.
 * @param <T> The type of the items.
 */
public final class SubsetCheckingStateMachine<T extends @Nullable Object> implements StateMachine<Set<T>, T, T> {
    private final Set<? extends T> subset;

    SubsetCheckingStateMachine(Set<? extends T> subset) {
        this.subset = subset;
    }

    @Override
    public Transition<Set<T>, T> apply(Set<T> state, T element) {
        Objects.requireNonNull(state, "state must not be null");
        state.remove(element);
        return Transition.to(state, element);
    }

    @Override
    public boolean isTerminal(Set<T> state) {
        Objects.requireNonNull(state, "state must not be null");
        return state.isEmpty();
    }

    @Override
    public Set<T> getInitialState() {
        return new HashSet<>(subset);
    }
}
