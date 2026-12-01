package com.codepoetics.protonpack.stateful;

import java.util.Objects;
import java.util.Spliterator;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

final class StatefulSpliterator<S extends @Nullable Object, I extends @Nullable Object, O extends @Nullable Object> implements Spliterator<Stream<? extends O>> {

    static <S extends @Nullable Object, I extends @Nullable Object, O extends @Nullable Object> StatefulSpliterator<S, I, O> over(Stream<? extends I> inputStream, StateMachine<S, ? super I, ? extends O> stateMachine) {
        return new StatefulSpliterator<>(inputStream.spliterator(), stateMachine.getInitialState(), stateMachine);
    }

    private final Spliterator<? extends I> inputSpliterator;
    private S state;
    private boolean isFinished;
    private final StateMachine<S, ? super I, ? extends O> stateMachine;

    private StatefulSpliterator(Spliterator<? extends I> inputSpliterator, S initialState, StateMachine<S, ? super I, ? extends O> stateMachine) {
        this.inputSpliterator = inputSpliterator;
        this.state = initialState;
        this.stateMachine = stateMachine;
    }

    public S getState() {
        return state;
    }

    @Override
    public boolean tryAdvance(Consumer<? super Stream<? extends O>> action) {
        Objects.requireNonNull(action, "action must not be null");
        return !isFinished
                && !stateMachine.isTerminal(state)
                && (inputSpliterator.tryAdvance(input -> acceptInput(input, action))
                || finish(action));
    }

    private void acceptInput(I input, Consumer<? super Stream<? extends O>> action) {
        Transition<S, ? extends O> transition = stateMachine.apply(state, input);
        action.accept(transition.outputs());
        state = transition.newState();
    }

    private boolean finish(Consumer<? super Stream<? extends O>> action) {
        action.accept(stateMachine.finish(state));
        isFinished = true;
        return true;
    }

    @Override
    public @Nullable Spliterator<Stream<? extends O>> trySplit() {
        return null;
    }

    @Override
    public long estimateSize() {
        return inputSpliterator.estimateSize();
    }

    /**
     * Only the input's order carries over: each input yields a stream of outputs, the machine may stop early, and
     * one more stream of final outputs may follow the last input.
     */
    @Override
    public int characteristics() {
        return inputSpliterator.characteristics() & Spliterator.ORDERED;
    }
}
