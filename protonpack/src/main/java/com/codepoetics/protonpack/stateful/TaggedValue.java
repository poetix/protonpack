package com.codepoetics.protonpack.stateful;

import org.jspecify.annotations.Nullable;

/**
 * A value tagged with the state a {@link TaggingStateMachine} was in after receiving it.
 * @param tag The tag.
 * @param value The tagged value.
 * @param <S> The type of the tag.
 * @param <T> The type of the value.
 */
public record TaggedValue<S extends @Nullable Object, T extends @Nullable Object>(S tag, T value) {

    /**
     * Tag a value.
     * @param tag The tag.
     * @param value The value to tag.
     * @param <S> The type of the tag.
     * @param <T> The type of the value.
     * @return The tagged value.
     */
    public static <S extends @Nullable Object, T extends @Nullable Object> TaggedValue<S, T> of(S tag, T value) {
        return new TaggedValue<>(tag, value);
    }

    /**
     * Gets the tag. Same as {@link #tag()}; kept for compatibility with protonpack 1.x.
     * @return The tag.
     */
    public S getTag() {
        return tag;
    }

    /**
     * Gets the tagged value. Same as {@link #value()}; kept for compatibility with protonpack 1.x.
     * @return The tagged value.
     */
    public T getValue() {
        return value;
    }

    @Override
    public String toString() {
        return String.format("Tagged(%s, %s)", tag, value);
    }
}
