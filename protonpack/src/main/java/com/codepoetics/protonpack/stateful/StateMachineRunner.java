package com.codepoetics.protonpack.stateful;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * Feeds inputs to a state machine one at a time, outside a stream, and keeps track of its state.
 * <p>
 * Unlike {@link Statefully}, a runner does not stop at terminal states: it applies every input it is given until
 * {@link #finish()} is called, after which it ignores further inputs.
 * @param <S> The type of the machine's states.
 * @param <I> The type of the inputs.
 * @param <O> The type of the outputs.
 */
public final class StateMachineRunner<S extends @Nullable Object, I extends @Nullable Object, O extends @Nullable Object> {

    /**
     * Creates a runner for the given machine, starting from the given state.
     * @param initialState The state to start from.
     * @param stateMachine The machine to run.
     * @param <S> The type of the machine's states.
     * @param <I> The type of the inputs.
     * @param <O> The type of the outputs.
     * @return The runner.
     */
    public static <S extends @Nullable Object, I extends @Nullable Object, O extends @Nullable Object> StateMachineRunner<S, I, O> create(S initialState, StateMachine<S, ? super I, ? extends O> stateMachine) {
        Objects.requireNonNull(stateMachine, "stateMachine must not be null");
        return new StateMachineRunner<>(initialState, stateMachine);
    }

    private S state;
    private boolean isFinished;
    private final StateMachine<S, ? super I, ? extends O> stateMachine;

    private StateMachineRunner(S state, StateMachine<S, ? super I, ? extends O> stateMachine) {
        this.state = state;
        this.stateMachine = stateMachine;
    }

    /**
     * Applies one input.
     * @param input The input.
     * @return The outputs of the transitions, in order; empty if the runner has finished.
     */
    public List<O> accept(I input) {
        return acceptOne(input).collect(Collectors.<O>toList());
    }

    /**
     * Applies the inputs in order.
     * @param first The first input.
     * @param remaining The other inputs.
     * @return The outputs of the transitions, in order; empty if the runner has finished.
     */
    @SafeVarargs
    public final List<O> accept(I first, I... remaining) {
        Objects.requireNonNull(remaining, "remaining must not be null");
        return accept(Stream.concat(Stream.of(first), Stream.of(remaining)));
    }

    /**
     * Applies the inputs in iteration order.
     * @param inputs The inputs.
     * @return The outputs of the transitions, in order; empty if the runner has finished.
     */
    public List<O> accept(Collection<? extends I> inputs) {
        Objects.requireNonNull(inputs, "inputs must not be null");
        return accept(inputs.stream());
    }

    /**
     * Applies the inputs in stream order.
     * @param inputs The inputs.
     * @return The outputs of the transitions, in order; empty if the runner has finished.
     */
    public List<O> accept(Stream<? extends I> inputs) {
        Objects.requireNonNull(inputs, "inputs must not be null");
        return inputs.flatMap(this::acceptOne).collect(Collectors.<O>toList());
    }

    /**
     * Applies one input, then finishes, as {@link #finish()} does.
     * @param input The input.
     * @return The outputs of the transitions, followed by the machine's final outputs.
     */
    public List<O> acceptAndFinish(I input) {
        List<O> results = accept(input);
        finishOutputs().forEach(results::add);
        return results;
    }

    /**
     * Applies the inputs in order, then finishes, as {@link #finish()} does.
     * @param first The first input.
     * @param remaining The other inputs.
     * @return The outputs of the transitions, followed by the machine's final outputs.
     */
    @SafeVarargs
    public final List<O> acceptAndFinish(I first, I... remaining) {
        Objects.requireNonNull(remaining, "remaining must not be null");
        return acceptAndFinish(Stream.concat(Stream.of(first), Stream.of(remaining)));
    }

    /**
     * Applies the inputs in iteration order, then finishes, as {@link #finish()} does.
     * @param inputs The inputs.
     * @return The outputs of the transitions, followed by the machine's final outputs.
     */
    public List<O> acceptAndFinish(Collection<? extends I> inputs) {
        Objects.requireNonNull(inputs, "inputs must not be null");
        return acceptAndFinish(inputs.stream());
    }

    /**
     * Applies the inputs in stream order, then finishes, as {@link #finish()} does.
     * @param inputs The inputs.
     * @return The outputs of the transitions, followed by the machine's final outputs.
     */
    public List<O> acceptAndFinish(Stream<? extends I> inputs) {
        Objects.requireNonNull(inputs, "inputs must not be null");
        List<O> results = accept(inputs);
        finishOutputs().forEach(results::add);
        return results;
    }

    private Stream<? extends O> acceptOne(I input) {
        if (isFinished) {
            return Stream.empty();
        }

        Transition<S, ? extends O> transition = stateMachine.apply(state, input);
        state = transition.newState();
        return transition.outputs();
    }

    /**
     * Finishes the run: the runner will ignore any further inputs.
     * @return The machine's final outputs for the current state (even if it is terminal), or an empty list if the runner
     *         had already finished.
     */
    public List<O> finish() {
        return finishOutputs().collect(Collectors.<O>toList());
    }

    private Stream<? extends O> finishOutputs() {
        if (isFinished) {
            return Stream.empty();
        }

        isFinished = true;
        return stateMachine.finish(state);
    }

    /**
     * Gets the machine's current state.
     * @return The current state.
     */
    public S getState() {
        return state;
    }
}
