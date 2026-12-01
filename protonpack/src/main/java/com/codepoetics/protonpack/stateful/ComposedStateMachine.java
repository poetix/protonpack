package com.codepoetics.protonpack.stateful;

import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * A state machine assembled from functions, as created by
 * {@link StateMachine#create(java.util.function.Supplier, java.util.function.BiFunction, java.util.function.Predicate, java.util.function.Function)}.
 * @param <S> The type of the machine's states.
 * @param <I> The type of the inputs.
 * @param <O> The type of the outputs.
 */
public final class ComposedStateMachine<S extends @Nullable Object, I extends @Nullable Object, O extends @Nullable Object> implements StateMachine<S, I, O> {

    private final Supplier<? extends S> initialStateSupplier;
    private final BiFunction<? super S, ? super I, Transition<S, O>> transitionFunction;
    private final Predicate<? super S> isTerminal;
    private final Function<? super S, ? extends Stream<O>> finisher;

    ComposedStateMachine(Supplier<? extends S> initialStateSupplier, BiFunction<? super S, ? super I, Transition<S, O>> transitionFunction, Predicate<? super S> isTerminal, Function<? super S, ? extends Stream<O>> finisher) {
        this.initialStateSupplier = initialStateSupplier;
        this.transitionFunction = transitionFunction;
        this.isTerminal = isTerminal;
        this.finisher = finisher;
    }

    @Override
    public S getInitialState() {
        return initialStateSupplier.get();
    }

    @Override
    public Transition<S, O> apply(S state, I input) {
        return transitionFunction.apply(state, input);
    }

    @Override
    public boolean isTerminal(S state) {
        return isTerminal.test(state);
    }

    @Override
    public Stream<O> finish(S finalState) {
        return finisher.apply(finalState);
    }

}
