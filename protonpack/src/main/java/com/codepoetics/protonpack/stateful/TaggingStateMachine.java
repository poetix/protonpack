package com.codepoetics.protonpack.stateful;

import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

/**
 * Outputs each input tagged with the state after it. See {@link StateMachines#tagging(Supplier, BiFunction, Predicate)}.
 * @param <S> The type of the states.
 * @param <T> The type of the inputs.
 */
public final class TaggingStateMachine<S extends @Nullable Object, T extends @Nullable Object> implements StateMachine<S, T, TaggedValue<S, T>> {
    private final Supplier<? extends S> initialStateSupplier;
    private final BiFunction<? super S, ? super T, ? extends S> stateTransitionFunction;
    private final Predicate<? super S> isTerminal;

    TaggingStateMachine(Supplier<? extends S> initialStateSupplier, BiFunction<? super S, ? super T, ? extends S> stateTransitionFunction, Predicate<? super S> isTerminal) {
        this.initialStateSupplier = initialStateSupplier;
        this.stateTransitionFunction = stateTransitionFunction;
        this.isTerminal = isTerminal;
    }

    @Override
    public Transition<S, TaggedValue<S, T>> apply(S state, T input) {
        S newState = stateTransitionFunction.apply(state, input);
        return Transition.to(newState, TaggedValue.of(newState, input));
    }

    @Override
    public boolean isTerminal(S state) {
        return isTerminal.test(state);
    }

    @Override
    public S getInitialState() {
        return initialStateSupplier.get();
    }
}
