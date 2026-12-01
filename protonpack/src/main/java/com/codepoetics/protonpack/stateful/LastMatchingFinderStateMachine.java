package com.codepoetics.protonpack.stateful;

import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * Finds the last item in the leading run of items that meet a condition, as used by
 * {@link Statefully#findLastMatching(java.util.stream.Stream, Predicate)}. It outputs that item (if any) once it sees an
 * item that does not meet the condition, which is a terminal state, or when it is finished.
 * <p>
 * Its state supplies the match found so far, or is null once a non-matching item has been seen.
 * @param <T> The type of the items.
 */
public final class LastMatchingFinderStateMachine<T> implements StateMachine<@Nullable Supplier<Stream<T>>, T, T> {

    private final Predicate<? super T> condition;

    LastMatchingFinderStateMachine(Predicate<? super T> condition) {
        this.condition = condition;
    }

    /**
     * Records {@code item} as the match so far if it meets the condition; otherwise outputs the match so far, if any,
     * and moves to the terminal state. The terminal state ({@code null}) is final: once in it, the machine stays there
     * and outputs nothing more, whatever the item.
     * @param state The match so far, or null if the machine is in its terminal state.
     * @param item The item to test.
     * @return The transition.
     * @throws NullPointerException if {@code item} is null.
     */
    @Override
    public Transition<@Nullable Supplier<Stream<T>>, T> apply(@Nullable Supplier<Stream<T>> state, T item) {
        Objects.requireNonNull(item, "item must not be null");
        if (state == null) {
            return Transition.to(null);
        }
        return condition.test(item)
                ? Transition.to(() -> Stream.of(item))
                : Transition.to(null, state.get());
    }

    @Override
    public boolean isTerminal(@Nullable Supplier<Stream<T>> state) {
        return state == null;
    }

    @Override
    public Stream<T> finish(@Nullable Supplier<Stream<T>> finalState) {
        return finalState == null ? Stream.empty() : finalState.get();
    }

    @Override
    public @Nullable Supplier<Stream<T>> getInitialState() {
        return Stream::empty;
    }
}
