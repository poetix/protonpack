package com.codepoetics.protonpack;

import com.codepoetics.protonpack.selectors.Selector;
import com.codepoetics.protonpack.selectors.Selectors;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class InterleaveTest {

    @Test public void
    round_robin_interleaving() {
        Stream<String> streamA = Stream.of("Peter", "Paul", "Mary");
        Stream<String> streamB = Stream.of("A", "B", "C", "D", "E");
        Stream<String> streamC = Stream.of("foo", "bar", "baz", "xyzzy");

        Stream<String> interleaved = StreamUtils.interleave(Selectors.roundRobin(), streamA, streamB, streamC);

        assertThat(interleaved.collect(Collectors.toList()), contains(
                "Peter", "A", "foo",
                "Paul", "B", "bar",
                "Mary", "C", "baz",
                "D", "xyzzy",
                "E"));
    }

    @Test public void
    sorted_interleaving() {
        Stream<String> streamA = Stream.of("Peter", "B", "xyzzy");
        Stream<String> streamB = Stream.of("A", "Paul", "C", "baz", "E");
        Stream<String> streamC = Stream.of("foo", "bar", "D", "Mary");

        Stream<String> interleaved = StreamUtils.interleave(Selectors.takeMin(),
                streamA.sorted(), streamB.sorted(), streamC.sorted());

        List<String> collected = interleaved.collect(Collectors.toList());

        assertThat(collected, contains("A", "B", "C", "D", "E", "Mary", "Paul", "Peter", "bar", "baz", "foo", "xyzzy"));
    }

    @Test public void
    prioritised_interleaving() {
        Stream<String> streamA = Stream.of("1 A1", "1 A2", "2 A3");
        Stream<String> streamB = Stream.of("2 B1", "1 B2", "1 B3");

        Function<String, Integer> priority = s -> Integer.valueOf(s.substring(0, 1));
        Stream<String> interleaved = StreamUtils.interleave(Selectors.takeMax(Comparator.comparing(priority)),
                streamA, streamB);

        List<String> collected = interleaved.collect(Collectors.toList());

        assertThat(collected, contains("2 B1", "1 A1", "1 B2", "1 A2", "2 A3", "1 B3"));
    }

    // The behaviours below are documented on interleave; interleaveBy is the replacement (see InterleaveByTest).

    @Test public void
    a_selector_lambda_for_a_concrete_element_type_fails_with_ClassCastException() {
        // Issue #43. If this starts passing, the javadoc of interleave and Selector needs updating.
        assertThrows(ClassCastException.class, () -> {
            Stream<String> interleaved = StreamUtils.interleave(options -> options[0] == null ? 1 : 0, Stream.of("a"), Stream.of("b"));
            interleaved.collect(Collectors.toList());
        });
        Selector<Integer> overIntegers = options -> options[0] == null ? 1 : 0;
        assertThrows(ClassCastException.class,
                () -> StreamUtils.interleave(overIntegers, Arrays.asList(Stream.of(1), Stream.of(2))).collect(Collectors.toList()));
    }

    @Test public void
    the_selector_is_given_the_same_object_array_on_every_call() {
        List<Object> arrays = new ArrayList<>();
        List<Integer> interleaved = StreamUtils.interleave(recording(Selectors.roundRobin(), arrays),
                Stream.of(1, 2), Stream.of(10)).collect(Collectors.toList());

        assertThat(interleaved, contains(1, 10, 2));
        assertThat(arrays.size(), equalTo(3));
        assertThat(arrays.get(0).getClass(), equalTo(Object[].class));
        assertThat(arrays, everyItem(sameInstance(arrays.get(0))));
    }

    private static <T> Selector<T> recording(Selector<T> selector, List<Object> arrays) {
        return options -> {
            arrays.add(options);
            return selector.apply(options);
        };
    }

    @Test public void
    an_index_out_of_range_fails_with_ArrayIndexOutOfBoundsException() {
        assertThrows(ArrayIndexOutOfBoundsException.class,
                () -> StreamUtils.interleave(alwaysIndex(2), Stream.of(1), Stream.of(2)).collect(Collectors.toList()));
    }

    @Test public void
    the_index_of_a_stream_that_has_run_out_emits_a_null() {
        // Stream 0 runs out after one value; the selector keeps choosing it, so nulls follow without end.
        List<Integer> interleaved = StreamUtils.interleave(alwaysIndex(0), Stream.of(1), Stream.of(2)).limit(3).collect(Collectors.toList());
        assertThat(interleaved, equalTo(Arrays.asList(1, null, null)));
    }

    private static <T> Selector<T> alwaysIndex(int index) {
        return options -> index;
    }
}
