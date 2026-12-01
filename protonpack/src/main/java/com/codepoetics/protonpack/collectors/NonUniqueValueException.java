package com.codepoetics.protonpack.collectors;

/**
 * Thrown by {@link CollectorUtils#unique()} and {@link CollectorUtils#uniqueNullable()} when a stream holds more than one item.
 */
public class NonUniqueValueException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient Object firstInstance;
    private final transient Object secondInstance;

    public NonUniqueValueException(Object firstInstance, Object secondInstance) {
        this.firstInstance = firstInstance;
        this.secondInstance = secondInstance;
    }

    @Override
    public String getMessage() {
        return String.format("Duplicate vales found: %s and %s", firstInstance, secondInstance);
    }
}
