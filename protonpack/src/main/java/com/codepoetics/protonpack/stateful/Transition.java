package com.codepoetics.protonpack.stateful;

import java.util.Objects;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * Represents a transition to a new state, together with zero or more outputs.
 * @param newState The state to transition to.
 * @param outputs The outputs from the transition.
 * @param <S> The type of the state to transition to.
 * @param <O> The type of the outputs from the transition.
 */
public record Transition<S extends @Nullable Object, O extends @Nullable Object>(S newState, Stream<O> outputs) {

  /**
   * Creates a transition.
   * @param newState The state to move to.
   * @param outputs The outputs emitted by the transition.
   */
  public Transition {
    Objects.requireNonNull(outputs, "outputs must not be null");
  }

  /**
   * Create a transition to a new state with zero or more outputs.
   * @param newState The state to transition to.
   * @param outputs The outputs from the transition.
   * @param <S> The type of the state to transition to.
   * @param <O> The type of the outputs from the transition.
   * @return The constructed transition.
   */
  @SafeVarargs
  public static <S extends @Nullable Object, O extends @Nullable Object> Transition<S, O> to(S newState, O... outputs) {
    Objects.requireNonNull(outputs, "outputs must not be null");
    return to(newState, Stream.of(outputs));
  }

  /**
   * Create a transition to a new state with the given outputs.
   * @param newState The state to transition to.
   * @param outputs The outputs from the transition.
   * @param <S> The type of the state to transition to.
   * @param <O> The type of the outputs.
   * @return The constructed transition.
   */
  public static <S extends @Nullable Object, O extends @Nullable Object> Transition<S, O> to(S newState, Stream<O> outputs) {
    Objects.requireNonNull(outputs, "outputs must not be null");
    return new Transition<>(newState, outputs);
  }

  /**
   * Gets the state to transition to. Same as {@link #newState()}; kept for compatibility with protonpack 1.x and protonpack-jdk8.
   * @return The new state to transition to.
   */
  public S getNewState() {
    return newState;
  }

  /**
   * Gets the outputs from the transition. Same as {@link #outputs()}; kept for compatibility with protonpack 1.x and protonpack-jdk8.
   * @return The outputs from the transition.
   */
  public Stream<O> getOutputs() {
    return outputs;
  }
}
