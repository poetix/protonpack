package com.codepoetics.protonpack;

import com.codepoetics.protonpack.collectors.CollectorUtils;
import com.codepoetics.protonpack.collectors.NonUniqueValueException;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.stream.Stream;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class UniqueTest {

    @Test public void
    returns_empty_for_empty_stream() {
        assertThat(Stream.empty().collect(CollectorUtils.unique()), equalTo(Optional.empty()));
    }

    @Test public void
    returns_unique_item() {
        assertThat(Stream.of(1, 2, 3).filter(i -> i > 2).collect(CollectorUtils.unique()), equalTo(Optional.of(3)));
    }

    @Test public void
    returns_unique_nullable_item() {
        assertThat(Stream.of(1, 2, 3).filter(i -> i > 2).collect(CollectorUtils.uniqueNullable()), equalTo(3));
    }

    @Test public void
    throws_exception_if_item_is_not_unique() {
        assertThrows(NonUniqueValueException.class, () ->
                Stream.of(1, 2, 3).filter(i -> i > 1).collect(CollectorUtils.unique()));
    }

    @Test public void
    non_unique_exception_message_names_the_duplicates() {
        NonUniqueValueException thrown = assertThrows(NonUniqueValueException.class, () ->
                Stream.of(1, 2, 3).filter(i -> i > 1).collect(CollectorUtils.unique()));

        assertThat(thrown.getMessage(), equalTo("Duplicate values found: 2 and 3"));
    }
}
