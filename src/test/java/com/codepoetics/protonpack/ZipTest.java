package com.codepoetics.protonpack;

import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;

public class ZipTest {

    @Test public void
    zips_a_pair_of_streams_of_same_length() {
        Stream<String> streamA = Stream.of("A", "B", "C");
        Stream<String> streamB  = Stream.of("Apple", "Banana", "Carrot");

        List<String> zipped = StreamUtils.zip(streamA, streamB, (a, b) -> a + " is for " + b).collect(Collectors.toList());

        assertThat(zipped, contains("A is for Apple", "B is for Banana", "C is for Carrot"));
    }

    @Test public void
    zips_a_pair_of_streams_where_first_stream_is_longer() {
        Stream<String> streamA = Stream.of("A", "B", "C", "D");
        Stream<String> streamB  = Stream.of("Apple", "Banana", "Carrot");

        List<String> zipped = StreamUtils.zip(streamA, streamB, (a, b) -> a + " is for " + b).collect(Collectors.toList());

        assertThat(zipped, contains("A is for Apple", "B is for Banana", "C is for Carrot"));
    }

    @Test public void
    zips_a_pair_of_streams_where_second_stream_is_longer() {
        Stream<String> streamA = Stream.of("A", "B", "C");
        Stream<String> streamB  = Stream.of("Apple", "Banana", "Carrot", "Doughnut");

        List<String> zipped = StreamUtils.zip(streamA, streamB, (a, b) -> a + " is for " + b).collect(Collectors.toList());

        assertThat(zipped, contains("A is for Apple", "B is for Banana", "C is for Carrot"));
    }

    @Test public void
    zips_a_stream_with_index() {
        Stream<String> source = Stream.of("Foo", "Bar", "Baz");

        List<Indexed<String>> zipped = StreamUtils.zipWithIndex(source).collect(Collectors.toList());

        assertThat(zipped, contains(
                Indexed.index(0, "Foo"),
                Indexed.index(1, "Bar"),
                Indexed.index(2, "Baz")));
    }

    @Test public void
    zips_a_stream_with_index_and_map() {
        Stream<String> source = Stream.of("Foo", "Bar", "Baz");

        List<Indexed<String>> zipped = StreamUtils.zipWithIndex(source).map(Indexed.mapping(String::toLowerCase)).collect(Collectors.toList());

        assertThat(zipped, contains(
                Indexed.index(0, "foo"),
                Indexed.index(1, "bar"),
                Indexed.index(2, "baz")));
    }

    @Test public void
    zips_a_trio_of_streams_of_same_length() {
        Stream<String> streamA = Stream.of("A", "B", "C");
        Stream<String> streamB = Stream.of("aggravating", "banausic", "complaisant");
        Stream<String> streamC  = Stream.of("Apple", "Banana", "Carrot");

        List<String> zipped = StreamUtils.zip(streamA, streamB, streamC, (a, b, c) -> a + " is for " + b + " " + c).collect(Collectors.toList());

        assertThat(zipped, contains("A is for aggravating Apple", "B is for banausic Banana", "C is for complaisant Carrot"));
    }

    @Test public void
    zips_a_list_of_streams_of_same_length() {
        Stream<String> streamA = Stream.of("A", "B", "C");
        Stream<String> streamB  = Stream.of("Apple", "Banana", "Carrot");

        List<String> zipped = StreamUtils.zip(Arrays.asList(streamA, streamB), l -> l.get(0) + " is for " + l.get(1)).collect(Collectors.toList());

        assertThat(zipped, contains("A is for Apple", "B is for Banana", "C is for Carrot"));
    }

    @Test public void
    zips_a_list_of_streams_where_first_stream_is_longer() {
        Stream<String> streamA = Stream.of("A", "B", "C", "D");
        Stream<String> streamB  = Stream.of("Apple", "Banana", "Carrot");

        List<String> zipped = StreamUtils.zip(Arrays.asList(streamA, streamB), l -> l.get(0) + " is for " + l.get(1)).collect(Collectors.toList());

        assertThat(zipped, contains("A is for Apple", "B is for Banana", "C is for Carrot"));
    }

    @Test public void
    zips_a_list_of_streams_where_second_stream_is_longer() {
        Stream<String> streamA = Stream.of("A", "B", "C");
        Stream<String> streamB  = Stream.of("Apple", "Banana", "Carrot", "Doughnut");

        List<String> zipped = StreamUtils.zip(Arrays.asList(streamA, streamB), l -> l.get(0) + " is for " + l.get(1)).collect(Collectors.toList());

        assertThat(zipped, contains("A is for Apple", "B is for Banana", "C is for Carrot"));
    }

    @Test public void
    zips_an_empty_list_of_streams_without_calling_combiner() {
        List<String> zipped = StreamUtils.zip(Collections.emptyList(),
                l -> {if (true) throw new AssertionError(); else return ".";})
                .collect(Collectors.toList());

        assertThat(zipped, is(empty()));
    }

    @Test public void
    zip_with_index_runs_the_source_close_handler_once() {
        // A regression guard only: a JDK stream runs its close handlers at most once however often close() is
        // called, so this passes even if zipWithIndex closes the source twice. The next test pins that.
        AtomicInteger closes = new AtomicInteger();
        Stream<String> source = Stream.of("Foo", "Bar").onClose(closes::incrementAndGet);

        StreamUtils.zipWithIndex(source).close();

        assertThat(closes.get(), equalTo(1));
    }

    @Test public void
    zip_with_index_calls_close_on_the_source_exactly_once() {
        // Counts calls to close() itself, which the JDK's idempotent close would hide from a close handler.
        AtomicInteger closeCalls = new AtomicInteger();
        Stream<String> delegate = Stream.of("Foo", "Bar");
        @SuppressWarnings("unchecked")
        Stream<String> source = (Stream<String>) Proxy.newProxyInstance(
                Stream.class.getClassLoader(), new Class<?>[]{Stream.class}, (proxy, method, args) -> {
                    if (method.getName().equals("close") && method.getParameterCount() == 0) {
                        closeCalls.incrementAndGet();
                    }
                    try {
                        return method.invoke(delegate, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });

        StreamUtils.zipWithIndex(source).close();

        assertThat(closeCalls.get(), equalTo(1));
    }
}
