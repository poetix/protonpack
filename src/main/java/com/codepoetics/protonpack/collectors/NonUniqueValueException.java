package com.codepoetics.protonpack.collectors;

import org.jspecify.annotations.Nullable;

/**
 * Thrown by {@link CollectorUtils#unique()} and {@link CollectorUtils#uniqueNullable()} when a stream holds more than one item.
 */
public class NonUniqueValueException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** The first item found. */
    private final transient @Nullable Object firstInstance;
    /** The second item found. */
    private final transient @Nullable Object secondInstance;

    /**
     * Creates an exception reporting the first two items found.
     * @param firstInstance The first item found.
     * @param secondInstance The second item found.
     */
    public NonUniqueValueException(@Nullable Object firstInstance, @Nullable Object secondInstance) {
        this.firstInstance = firstInstance;
        this.secondInstance = secondInstance;
    }

    @Override
    public String getMessage() {
        return String.format("Duplicate values found: %s and %s", firstInstance, secondInstance);
    }
}
