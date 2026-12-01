package com.codepoetics.protonpack.stateful;

import java.util.Objects;

/**
 * A value tagged with the state a {@link TaggingStateMachine} was in after receiving it.
 * @param <S> The type of the tag.
 * @param <T> The type of the value.
 */
public final class TaggedValue<S, T> {

  /**
   * Tag a value.
   * @param tag The tag.
   * @param value The value to tag.
   * @param <S> The type of the tag.
   * @param <T> The type of the value.
   * @return The tagged value.
   */
  public static <S, T> TaggedValue<S, T> of(S tag, T value) {
    return new TaggedValue<>(tag, value);
  }

  private final S tag;
  private final T value;

  private TaggedValue(S tag, T value) {
    this.tag = tag;
    this.value = value;
  }

  /**
   * Gets the tag.
   * @return The tag.
   */
  public S getTag() {
    return tag;
  }

  /**
   * Gets the tagged value.
   * @return The tagged value.
   */
  public T getValue() {
    return value;
  }

  @Override
  public boolean equals(Object o) {
    return this == o
        || (o instanceof TaggedValue
    && Objects.equals(((TaggedValue) o).tag, tag)
    && Objects.equals(((TaggedValue) o).value, value));
  }

  @Override
  public int hashCode() {
    return Objects.hash(tag, value);
  }

  @Override
  public String toString() {
    return String.format("Tagged(%s, %s)", tag, value);
  }
}
