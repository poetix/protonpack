package com.codepoetics.protonpack;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

public class SkipWhileTest {

    @Test public void
    skip_while_skips_items_while_condition_is_met() {
        Stream<Integer> ints = Stream.of(1,2,3,4,5,6,7,8,9,10);
        Stream<Integer> skipped = StreamUtils.skipWhile(ints, i -> i < 4);

        List<Integer> collected = skipped.collect(Collectors.toList());

        assertThat(collected, contains(4, 5, 6, 7, 8, 9, 10));
    }

    @Test public void
    skip_while_inclusive_skips_items_while_condition_is_met_but_includes_first_condition_breaker() {
        Stream<Integer> ints = Stream.of(1,2,3,4,5,6,7,8,9,10);
        Stream<Integer> skipped = StreamUtils.skipWhileInclusive(ints, i -> i < 4);

        List<Integer> collected = skipped.collect(Collectors.toList());

        assertThat(collected, contains(5, 6, 7, 8, 9, 10));
    }

    @Test public void
    skip_until_takes_items_until_condition_is_met() {
        Stream<Integer> ints = Stream.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        Stream<Integer> skipped = StreamUtils.skipUntil(ints, i -> i > 4);

        List<Integer> collected = skipped.collect(Collectors.toList());

        assertThat(collected, contains(5, 6, 7, 8, 9, 10));
    }

    @Test public void
    skip_until_inclusive_skips_items_until_condition_is_met_but_includes_first_condition_meeter() {
        Stream<Integer> ints = Stream.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        Stream<Integer> skipped = StreamUtils.skipUntilInclusive(ints, i -> i > 4);

        List<Integer> collected = skipped.collect(Collectors.toList());

        assertThat(collected, contains(6, 7, 8, 9, 10));
    }

    @Test public void
    skip_until_retains_sorted_property() {
        Stream<Integer> sortedInts = Stream.of(5, 4, 3, 2, 1).sorted();
        Stream<Integer> skipped = StreamUtils.skipUntil(sortedInts, i -> i > 3);

        List<Integer> collected = skipped.collect(Collectors.toList());

        assertThat(collected, contains(4, 5));
    }

    @SuppressWarnings("deprecation")
    @Test public void
    skip_methods_return_sequential_streams_from_parallel_sources() {
        Stream<Integer> skipWhile = StreamUtils.skipWhile(Stream.of(1, 2, 3, 4, 5).parallel(), i -> i < 3);
        Stream<Integer> skipWhileInclusive = StreamUtils.skipWhileInclusive(Stream.of(1, 2, 3, 4, 5).parallel(), i -> i < 3);
        Stream<Integer> skipUntil = StreamUtils.skipUntil(Stream.of(1, 2, 3, 4, 5).parallel(), i -> i > 2);
        Stream<Integer> skipUntilInclusive = StreamUtils.skipUntilInclusive(Stream.of(1, 2, 3, 4, 5).parallel(), i -> i > 2);

        assertThat(Arrays.asList(skipWhile.isParallel(), skipWhileInclusive.isParallel(), skipUntil.isParallel(), skipUntilInclusive.isParallel()),
                contains(false, false, false, false));

        assertThat(skipWhile.collect(Collectors.toList()), contains(3, 4, 5));
        assertThat(skipWhileInclusive.collect(Collectors.toList()), contains(4, 5));
        assertThat(skipUntil.collect(Collectors.toList()), contains(3, 4, 5));
        assertThat(skipUntilInclusive.collect(Collectors.toList()), contains(4, 5));
    }

    // A regression guard, not a test of the change that added .sequential(): sequential() returns the same
    // pipeline, so the source's close handler carries over with or without it. It would catch a future
    // rewrite that builds a new stream (from the spliterator, say) and forgets onClose(source::close).
    @SuppressWarnings("deprecation")
    @Test public void
    skip_while_and_skip_until_keep_the_source_close_handler() {
        AtomicInteger closes = new AtomicInteger();

        StreamUtils.skipWhile(Stream.of(1, 2, 3).parallel().onClose(closes::incrementAndGet), i -> i < 2).close();
        StreamUtils.skipUntil(Stream.of(1, 2, 3).parallel().onClose(closes::incrementAndGet), i -> i > 1).close();

        assertThat(closes.get(), equalTo(2));
    }
}
