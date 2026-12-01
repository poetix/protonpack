package com.codepoetics.protonpack.stateful;

import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

// The state type is internal: callers use this machine via Statefully.window or StateMachines, never naming Window.
/**
 * Applies a reducer to sliding windows over its inputs. See {@link StateMachines#windowingStateMachine(int, Function)}.
 * @param <T> The type of the inputs.
 * @param <R> The type of the reducer's result.
 */
@SuppressWarnings("exports")
public final class WindowingStateMachine<T extends @Nullable Object, R extends @Nullable Object> implements StateMachine<Window<T>, T, R> {

    private final int size;
    private final Function<? super Stream<T>, ? extends R> reducer;

    WindowingStateMachine(int size, Function<? super Stream<T>, ? extends R> reducer) {
        this.size = size;
        this.reducer = reducer;
    }

    @Override
    public Transition<Window<T>, R> apply(Window<T> window, T item) {
        Objects.requireNonNull(window, "window must not be null");
        Window<T> newWindow = window.add(item);
        return Transition.to(newWindow, newWindow.reduce(reducer));
    }

    @Override
    public Window<T> getInitialState() {
        return Window.initialise(size);
    }
}
